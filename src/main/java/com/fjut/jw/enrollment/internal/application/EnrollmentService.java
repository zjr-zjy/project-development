package com.fjut.jw.enrollment.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseEnrollmentDto;
import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.enrollment.internal.web.dto.DropResultDto;
import com.fjut.jw.enrollment.internal.web.dto.EnrollResultDto;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.ports.GradeStatusPort;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentStatusDto;
import jakarta.persistence.EntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * 选课与退课事务(FR-ENR-02/03,角色 D)。
 * 选课校验顺序固定:学籍 → 课程状态 → 重复选课 → 名额,错误提示按最先失败项返回;
 * 容量占用必须通过 CourseApi.reserveSeat 条件更新在选课事务内完成,禁止"先查余量再插入";
 * (student_id, course_id) 唯一约束是重复选课的最终兜底;已退记录复用恢复为"已选",不新增行;
 * reserveSeat 与选课记录写入在同一事务,任一步失败整体回滚,名额不会泄漏。
 */
@Service
public class EnrollmentService {

    /** 课程状态:开放选课(与 course 模块状态机一致) */
    private static final String COURSE_STATUS_OPEN = "开放选课";

    /** 学籍状态:在读(仅"在读"可选课) */
    private static final String STUDENT_STATUS_ENROLLED = "在读";

    private final EnrollmentRepository repository;
    private final StudentApi studentApi;
    private final CourseApi courseApi;
    private final CurrentUserService currentUserService;
    private final EntityManager entityManager;
    private final GradeStatusPort gradeStatusPort;
    private final EnrollmentEventService eventService;

    public EnrollmentService(EnrollmentRepository repository,
                             StudentApi studentApi,
                             CourseApi courseApi,
                             CurrentUserService currentUserService,
                             EntityManager entityManager,
                             GradeStatusPort gradeStatusPort,
                             EnrollmentEventService eventService) {
        this.repository = repository;
        this.studentApi = studentApi;
        this.courseApi = courseApi;
        this.currentUserService = currentUserService;
        this.entityManager = entityManager;
        this.gradeStatusPort = gradeStatusPort;
        this.eventService = eventService;
    }

    /**
     * 提交选课(FR-ENR-02,分工 D 6.1):
     * (1)按会话确定学生身份;(2)学籍非"在读"返回 5001;
     * (3)课程非"开放选课"返回 5003,余量为 0 直接返回 5002;
     * (4)已存在"已选"记录返回 5004,"已退"记录进入重选复用;
     * (5)reserveSeat 原子占用名额,false 时按最新状态区分 5002/5003;
     * (6)写入新记录或复用更新;并发唯一键冲突按 6.3 重查:已选返回 5004,已退重试一次复用;
     * (7)返回选课记录 ID 与最新余量。事件持久化与投递由 D-06 提供。
     */
    @Transactional
    public EnrollResultDto enroll(Long courseId) {
        CurrentUserDto user = currentUserService.requireRole(Role.STUDENT);
        Long studentId = user.refId();

        // (2) 学籍校验:仅"在读"可选课,学生不存在同样拒绝
        StudentStatusDto student = studentApi.getStatus(studentId);
        if (!student.exists() || !STUDENT_STATUS_ENROLLED.equals(student.status())) {
            throw new BusinessException(ErrorCode.ENROLL_STUDENT_STATUS_DENIED);
        }

        // (3) 课程状态与余量预检:余量查询只用于提前给出明确提示,最终以 reserveSeat 结果为准
        CourseEnrollmentDto course = courseApi.getForEnrollment(courseId);
        if (!COURSE_STATUS_OPEN.equals(course.status())) {
            throw new BusinessException(ErrorCode.ENROLL_COURSE_NOT_OPEN);
        }
        if (course.remaining() == null || course.remaining() <= 0) {
            throw new BusinessException(ErrorCode.ENROLL_CAPACITY_FULL);
        }

        // (4) 重复选课预检:唯一键冲突只处理并发窗口,正常重复由查询提前拦截
        Optional<Enrollment> existing = repository.findByStudentIdAndCourseId(studentId, courseId);
        if (existing.isPresent()
                && EnrollmentStatus.ENROLLED.label().equals(existing.get().getStatus())) {
            throw new BusinessException(ErrorCode.ENROLL_DUPLICATED);
        }

        // (5) 原子占用名额:条件更新,status='开放选课' 且 selected_count < capacity;
        //     false 时必须区分"已满"和"状态已变",不统一提示系统错误
        if (!courseApi.reserveSeat(courseId)) {
            CourseEnrollmentDto latest = courseApi.getForEnrollment(courseId);
            if (!COURSE_STATUS_OPEN.equals(latest.status())) {
                throw new BusinessException(ErrorCode.ENROLL_COURSE_NOT_OPEN);
            }
            throw new BusinessException(ErrorCode.ENROLL_CAPACITY_FULL);
        }

        // (6) 写入选课记录:新记录插入;已退记录复用恢复为"已选",不新增行
        LocalDateTime now = LocalDateTime.now();
        try {
            if (existing.isPresent()) {
                Enrollment saved = flipExistingToEnrolled(existing.get().getId(), now);
                eventService.append(saved);
                return buildResult(saved, course);
            }
            Enrollment enrollment = new Enrollment();
            enrollment.setStudentId(studentId);
            enrollment.setCourseId(courseId);
            enrollment.setStatus(EnrollmentStatus.ENROLLED.label());
            enrollment.setEnrollTime(now);
            Enrollment saved = repository.saveAndFlush(enrollment);
            eventService.append(saved);
            return buildResult(saved, course);
        } catch (DataIntegrityViolationException conflict) {
            // 清空持久化上下文:失败的插入仍挂在会话里,重查的自动 flush 会再次抛出同一异常
            entityManager.clear();
            // 并发窗口:两人同时为同一 (student, course) 插入;重查后按状态处理
            Enrollment concurrent = repository.findByStudentIdAndCourseId(studentId, courseId).orElse(null);
            if (concurrent == null) {
                throw new BusinessException(ErrorCode.ENROLL_CONFLICT_RETRY);
            }
            if (EnrollmentStatus.ENROLLED.label().equals(concurrent.getStatus())) {
                throw new BusinessException(ErrorCode.ENROLL_DUPLICATED);
            }
            // 已退:重试一次复用更新
            Enrollment saved = flipExistingToEnrolled(concurrent.getId(), now);
            eventService.append(saved);
            return buildResult(saved, course);
        }
    }

    /**
     * 复用更新(D-08 并发防护):仅当记录仍为"已退"时条件翻转为"已选"。
     * 并发窗口下另一事务已复用(受影响 0 行)时重查:已选返回 5004(本事务回滚释放已占名额),
     * 仍为已退则重试一次,仍未翻转返回 5008;清空持久化上下文避免提交时旧实体值覆盖条件更新。
     */
    private Enrollment flipExistingToEnrolled(Long enrollmentId, LocalDateTime now) {
        int flipped = repository.flipStatus(enrollmentId,
                EnrollmentStatus.ENROLLED.label(), now, EnrollmentStatus.DROPPED.label());
        if (flipped == 0) {
            Enrollment current = repository.findById(enrollmentId).orElse(null);
            if (current != null && EnrollmentStatus.ENROLLED.label().equals(current.getStatus())) {
                throw new BusinessException(ErrorCode.ENROLL_DUPLICATED);
            }
            flipped = repository.flipStatus(enrollmentId,
                    EnrollmentStatus.ENROLLED.label(), now, EnrollmentStatus.DROPPED.label());
            if (flipped == 0) {
                throw new BusinessException(ErrorCode.ENROLL_CONFLICT_RETRY);
            }
        }
        entityManager.clear();
        return repository.findById(enrollmentId).orElseThrow();
    }

    /**
     * 组装返回:选课记录 ID(Long 序列化为字符串)+ 本事务占用 1 个名额后的余量。
     * 余量按预检值减 1 计算,不回读课程表:reserveSeat 的条件更新不经过持久化上下文,
     * 同一事务内回读会命中一级缓存拿到旧值。
     */
    private EnrollResultDto buildResult(Enrollment enrollment, CourseEnrollmentDto courseBeforeEnroll) {
        return new EnrollResultDto(String.valueOf(enrollment.getId()),
                enrollment.getStatus(),
                courseBeforeEnroll.remaining() - 1);
    }

    /**
     * 退课(FR-ENR-03,分工 D 6.2),校验顺序固定:
     * (1)记录存在、属于当前学生且状态为"已选",否则 5007;
     * (2)退课窗口:退课截止不晚于选课截止,课程已截止/已结课/停用即窗口关闭,返回 5005;
     * (3)成绩状态经 shared 的 GradeStatusPort 校验(fail-closed):已录入/缺考/缓考/已发布返回 5006,
     *    端口调用异常同样按不可退课处理,不得默认放行;
     * (4)同一事务内将记录置为"已退"、写入退课时间并调用 releaseSeat 释放名额;
     *    释放异常时整体回滚,避免出现"已退但名额未释放"的半成品数据。
     * 已退记录保留,重新选课时由 enroll 复用恢复为"已选",不新增行。
     */
    @Transactional
    public DropResultDto drop(Long enrollmentId) {
        CurrentUserDto user = currentUserService.requireRole(Role.STUDENT);
        Long studentId = user.refId();

        // (1) 记录归属与状态校验:仅本人的"已选"记录可退
        Enrollment record = repository.findById(enrollmentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ENROLL_RECORD_NOT_FOUND));
        if (!studentId.equals(record.getStudentId())
                || !EnrollmentStatus.ENROLLED.label().equals(record.getStatus())) {
            throw new BusinessException(ErrorCode.ENROLL_RECORD_NOT_FOUND);
        }

        // (2) 退课窗口校验:课程须仍处于"开放选课"
        CourseEnrollmentDto course = courseApi.getForEnrollment(record.getCourseId());
        if (!COURSE_STATUS_OPEN.equals(course.status())) {
            throw new BusinessException(ErrorCode.ENROLL_DROP_WINDOW_CLOSED);
        }

        // (3) 成绩状态校验(fail-closed):端口异常按不可退课处理
        boolean gradeLocked;
        try {
            gradeLocked = gradeStatusPort.hasEnteredOrPublished(studentId, record.getCourseId());
        } catch (Exception portFailure) {
            throw new BusinessException(ErrorCode.ENROLL_GRADE_LOCKED, "成绩状态校验不可用,暂不可退课");
        }
        if (gradeLocked) {
            throw new BusinessException(ErrorCode.ENROLL_GRADE_LOCKED);
        }

        // (4) 同一事务:置为已退 + 记录退课时间 + 释放名额
        record.setStatus(EnrollmentStatus.DROPPED.label());
        record.setDropTime(LocalDateTime.now());
        repository.save(record);
        if (!courseApi.releaseSeat(record.getCourseId())) {
            // 计数为 0 而记录仍为"已选"属于计数异常,回滚保护数据一致
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "名额释放异常,请稍后重试");
        }
        return new DropResultDto(String.valueOf(record.getId()), true, course.remaining() + 1);
    }
}
