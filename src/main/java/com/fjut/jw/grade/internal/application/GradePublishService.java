package com.fjut.jw.grade.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeRatio;
import com.fjut.jw.grade.internal.domain.GradeStatus;
import com.fjut.jw.grade.internal.infrastructure.GradeRatioRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 成绩发布(角色 E,E-05)。
 * 流程(任务书 6.3):课程归属 → 成绩录入期(fail-closed,6008)→ 名单完整性(6003,含未录入人数)
 * → 批量写入 published_at 并由 @Audited 记录发布审计。
 * 发布口径(经管理员确认):发布以 published_at 标记,状态保留原值(已录入/缺考/缓考不变),不再流转"已发布";
 * 发布后教师端只读(6005),学生查询立即可见(E-06)。
 * 仅已录入(含分数)、缺考、缓考视为完成;待录入或无成绩记录计入未完成人数。
 */
@Service
public class GradePublishService {

    private static final String STATUS_PENDING = "待录入";
    private static final String STATUS_ENTERED = "已录入";

    private final CourseApi courseApi;
    private final ObjectProvider<EnrollmentApi> enrollmentApiProvider;
    private final GradeRepository gradeRepository;
    private final GradeRatioRepository gradeRatioRepository;
    private final GradeEntryPeriodService gradeEntryPeriodService;

    public GradePublishService(CourseApi courseApi,
                               ObjectProvider<EnrollmentApi> enrollmentApiProvider,
                               GradeRepository gradeRepository,
                               GradeRatioRepository gradeRatioRepository,
                               GradeEntryPeriodService gradeEntryPeriodService) {
        this.courseApi = courseApi;
        this.enrollmentApiProvider = enrollmentApiProvider;
        this.gradeRepository = gradeRepository;
        this.gradeRatioRepository = gradeRatioRepository;
        this.gradeEntryPeriodService = gradeEntryPeriodService;
    }

    /**
     * 发布课程成绩:单事务完成完整性校验与 published_at 写入;失败整批回滚。
     * 名单完整性与发布口径以"有效选课名单"为准,已退记录不要求成绩也不参与发布。
     *
     * @param courseId 课程主键(教师须为本人课程)
     * @param user     当前教师
     */
    @Transactional
    public void publish(Long courseId, CurrentUserDto user) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        if (!course.teacherId().equals(user.refId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        gradeEntryPeriodService.requireOpen(course.semester());

        List<EnrollmentStudentDto> students = requireEnrollmentApi().listActiveStudents(courseId);
        Map<Long, Grade> grades = gradeRepository
                .findByEnrollmentIdIn(students.stream().map(EnrollmentStudentDto::enrollmentId).toList())
                .stream()
                .collect(Collectors.toMap(Grade::getEnrollmentId, Function.identity()));

        long incomplete = students.stream()
                .filter(student -> isIncomplete(grades.get(student.enrollmentId())))
                .count();
        if (incomplete > 0) {
            throw new BusinessException(ErrorCode.GRADE_PUBLISH_INCOMPLETE,
                    "存在 " + incomplete + " 名学生未录入成绩");
        }

        LocalDateTime now = LocalDateTime.now();
        for (EnrollmentStudentDto student : students) {
            Grade grade = grades.get(student.enrollmentId());
            grade.setPublishedAt(now);
            gradeRepository.save(grade);
        }
        lockCourseRatio(course);
    }

    /**
     * 比例随该课程成绩首次发布锁定(E-11):存在课程级比例行则置 locked=1,
     * 之后改动返回 6010;无课程级行时不创建(避免一期旧课程号超 V7006 VARCHAR(7) 约束),
     * 设置接口侧以"存在已发布成绩"兜底判定锁定。
     */
    private void lockCourseRatio(CourseBasicDto course) {
        gradeRatioRepository.findById(course.courseNo()).ifPresent(ratio -> {
            if (!Boolean.TRUE.equals(ratio.getLocked())) {
                ratio.setLocked(Boolean.TRUE);
                gradeRatioRepository.save(ratio);
            }
        });
    }

    /** 未完成:无成绩记录、待录入、或已录入但无分数 */
    private boolean isIncomplete(Grade grade) {
        if (grade == null || STATUS_PENDING.equals(grade.getStatus())) {
            return true;
        }
        return STATUS_ENTERED.equals(grade.getStatus()) && grade.getScore() == null;
    }

    private EnrollmentApi requireEnrollmentApi() {
        EnrollmentApi enrollmentApi = enrollmentApiProvider.getIfAvailable();
        if (enrollmentApi == null) {
            throw new IllegalStateException("EnrollmentApi 实现尚未交付(D-05),成绩发布暂不可用");
        }
        return enrollmentApi;
    }
}
