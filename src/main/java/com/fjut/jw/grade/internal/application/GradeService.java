package com.fjut.jw.grade.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.AdminModifyResultDto;
import com.fjut.jw.grade.GradeRosterItemDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeChangeLog;
import com.fjut.jw.grade.internal.domain.GradeRatio;
import com.fjut.jw.grade.internal.domain.GradeStatus;
import com.fjut.jw.grade.internal.infrastructure.GradeChangeLogRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRatioRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.grade.internal.web.dto.AdminModifyRequest;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest.BatchGradeItem;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 成绩录入与批量保存(角色 E,E-04;E-12 分项改造)。
 * 名单以 EnrollmentApi.listActiveStudents(D-01 冻结契约)为主数据左连接成绩记录;
 * 批量保存逐条校验(记录归属/已发布/选课有效/成绩范围/乐观锁版本)后单事务提交,任一条失败整批回滚;
 * 录入同步换算绩点(59.9→0、60→1.0、100→4.0 封顶);缺考/缓考由教师显式标记,不参与绩点。
 * E-12 分项模式:条目提供四分项(作业/平时/实验/期末,全项必填)时按课程比例加权计算总评并
 * 四舍五入取整,比例取课程级配置、未配置时回落 DEFAULT 默认模板;实验分项仅教师可写(6012),
 * 管理员代录走单列总分模式,实验列锁定留空;仅提供 score 的条目保持一期单列模式并清空分项列。
 *
 * 联调说明(E-04 预开发):
 * (1) EnrollmentApi 实现由 D-05 交付,当前以 ObjectProvider 延迟解析,bean 缺失时名单与批量保存
 *     抛出明确异常,不阻断主上下文与他人测试;
 * (2) 成绩录入期校验属于发布环节(E-05),保存草稿不做时间窗校验;
 * (3) 已发布成绩教师不可修改(6005),管理员修改走 E-07 接口。
 */
@Service
public class GradeService {

    /** 批量保存单次上限(任务书 6.2) */
    private static final int BATCH_LIMIT = 100;
    /** 百分制边界 */
    private static final BigDecimal MIN_SCORE = BigDecimal.ZERO;
    private static final BigDecimal MAX_SCORE = new BigDecimal("100");
    /** 加权求和的分母 */
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** 缺考/缓考标记值,与 V6001 CHECK 约束一致 */
    private static final String STATUS_ABSENT = "缺考";
    private static final String STATUS_DEFERRED = "缓考";
    private static final String STATUS_ENTERED = "已录入";

    private final ObjectProvider<EnrollmentApi> enrollmentApiProvider;
    private final CourseApi courseApi;
    private final GradeRepository gradeRepository;
    private final GradeChangeLogRepository gradeChangeLogRepository;
    private final GradeRatioRepository gradeRatioRepository;
    private final GpaService gpaService;

    public GradeService(ObjectProvider<EnrollmentApi> enrollmentApiProvider,
                        CourseApi courseApi,
                        GradeRepository gradeRepository,
                        GradeChangeLogRepository gradeChangeLogRepository,
                        GradeRatioRepository gradeRatioRepository,
                        GpaService gpaService) {
        this.enrollmentApiProvider = enrollmentApiProvider;
        this.courseApi = courseApi;
        this.gradeRepository = gradeRepository;
        this.gradeChangeLogRepository = gradeChangeLogRepository;
        this.gradeRatioRepository = gradeRatioRepository;
        this.gpaService = gpaService;
    }

    /**
     * 课程成绩名单:有效选课名单左连接成绩记录,按学号排序。
     * 教师仅限本人课程,管理员不限(FR-GRD-03 数据权限,学生查询走 E-06 本人成绩)。
     */
    public List<GradeRosterItemDto> roster(Long courseId, CurrentUserDto user) {
        CourseBasicDto course = requireOwnedCourse(courseId, user);
        List<EnrollmentStudentDto> students = requireEnrollmentApi().listActiveStudents(course.courseId());
        Map<Long, Grade> grades = gradeRepository
                .findByEnrollmentIdIn(students.stream().map(EnrollmentStudentDto::enrollmentId).toList())
                .stream()
                .collect(Collectors.toMap(Grade::getEnrollmentId, Function.identity()));
        return students.stream()
                .sorted(Comparator.comparing(EnrollmentStudentDto::studentNo))
                .map(student -> toItem(student, grades.get(student.enrollmentId())))
                .toList();
    }

    /**
     * 批量保存成绩(FR-GRD-01):逐条校验后单事务提交,任一条失败整批回滚,成功返回最新名单。
     * 校验顺序:条数上限 → 记录归属 → 已发布 → 选课有效 → 成绩范围/标记互斥 → 乐观锁版本。
     */
    @Transactional
    public List<GradeRosterItemDto> batchSave(Long courseId, BatchGradeRequest request, CurrentUserDto user) {
        CourseBasicDto course = requireOwnedCourse(courseId, user);
        EnrollmentApi enrollmentApi = requireEnrollmentApi();
        List<BatchGradeItem> items = request.items();
        if (items.size() > BATCH_LIMIT) {
            throw new BusinessException(ErrorCode.GRADE_BATCH_TOO_LARGE);
        }
        LocalDateTime now = LocalDateTime.now();
        for (BatchGradeItem item : items) {
            Grade grade = requireOwnedGrade(item, courseId);
            requireEditableAndActive(grade, enrollmentApi, courseId);
            BigDecimal newScore;
            String newStatus;
            if (item.hasAnyComponent()) {
                newScore = resolveComponentScore(item, user, course.courseNo());
                newStatus = STATUS_ENTERED;
                applyComponents(grade, item);
            } else {
                newScore = resolveScore(item);
                newStatus = resolveStatus(item, newScore);
                clearComponents(grade);
            }
            // 乐观锁版本:与库内 updated_at 秒级比对(6004),避免覆盖他人修改
            LocalDateTime stored = grade.getUpdatedAt();
            if (stored == null || !stored.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                    .equals(item.updatedAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS))) {
                throw new BusinessException(ErrorCode.GRADE_VERSION_CONFLICT,
                        "数据已被他人修改,请刷新后重试: gradeId=" + grade.getId());
            }
            grade.setScore(newScore);
            grade.setStatus(newStatus);
            grade.setGradePoint(gpaService.toPoint(newScore));
            grade.setRecordedBy(user.refId());
            grade.setRecordedAt(now);
            gradeRepository.save(grade);
        }
        return roster(courseId, user);
    }

    /**
     * 管理员修改已发布成绩(E-07,FR-GRD-02):原因必填(请求校验 ≥5 字),
     * 服务端校验记录存在(6002)、已发布(6009)与乐观锁版本(6004),单事务完成:
     * 重算绩点并更新成绩 → 写 grade_change_log 前后值 → 审计由控制器 @Audited 记录;
     * 修改不改变选课记录,也不触发选课事件;recorded_by 保留最后一次教师录入人,recorded_at 更新。
     */
    @Transactional
    public AdminModifyResultDto adminModify(Long gradeId, AdminModifyRequest request, CurrentUserDto user) {
        Grade grade = gradeRepository.findById(gradeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GRADE_RECORD_NOT_IN_COURSE,
                        "成绩记录不存在: gradeId=" + gradeId));
        if (grade.getPublishedAt() == null) {
            throw new BusinessException(ErrorCode.GRADE_NOT_PUBLISHED);
        }
        LocalDateTime stored = grade.getUpdatedAt();
        if (stored == null || !stored.truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                .equals(request.updatedAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS))) {
            throw new BusinessException(ErrorCode.GRADE_VERSION_CONFLICT);
        }
        String gradeIdLabel = String.valueOf(gradeId);
        BigDecimal oldScore = grade.getScore();
        BigDecimal newScore = checkScoreAndMutex(request.score(), request.status(), gradeIdLabel);
        String newStatus = resolveStatusFor(newScore, request.status(), gradeIdLabel);
        BigDecimal newPoint = gpaService.toPoint(newScore);

        grade.setScore(newScore);
        grade.setStatus(newStatus);
        grade.setGradePoint(newPoint);
        grade.setRecordedAt(LocalDateTime.now());
        gradeRepository.save(grade);

        GradeChangeLog changeLog = new GradeChangeLog();
        changeLog.setGradeId(gradeId);
        changeLog.setOldScore(oldScore);
        changeLog.setNewScore(newScore);
        changeLog.setReason(request.reason());
        changeLog.setOperatorId(user.userId());
        gradeChangeLogRepository.save(changeLog);

        return new AdminModifyResultDto(gradeIdLabel, oldScore, newScore, newPoint);
    }

    /** 课程归属校验:教师仅限本人课程;管理员放行 */
    private CourseBasicDto requireOwnedCourse(Long courseId, CurrentUserDto user) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        if (user.role() == Role.TEACHER && !course.teacherId().equals(user.refId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return course;
    }

    /** 记录归属校验:成绩必须存在且属于目标课程(6002) */
    private Grade requireOwnedGrade(BatchGradeItem item, Long courseId) {
        if (item.gradeId() == null || item.gradeId().isBlank()) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "成绩条目缺少 gradeId");
        }
        long gradeId;
        try {
            gradeId = Long.parseLong(item.gradeId().trim());
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "gradeId 非法: " + item.gradeId());
        }
        Grade grade = gradeRepository.findById(gradeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.GRADE_RECORD_NOT_IN_COURSE,
                        "成绩记录不存在: gradeId=" + item.gradeId()));
        if (!grade.getCourseId().equals(courseId)) {
            throw new BusinessException(ErrorCode.GRADE_RECORD_NOT_IN_COURSE,
                    "成绩记录不属于该课程: gradeId=" + item.gradeId());
        }
        return grade;
    }

    /** 已发布不可改(6005) + 选课有效(6006,已退记录不要求录入) */
    private void requireEditableAndActive(Grade grade, EnrollmentApi enrollmentApi, Long courseId) {
        if (grade.getPublishedAt() != null) {
            throw new BusinessException(ErrorCode.GRADE_PUBLISHED_IMMUTABLE);
        }
        if (!enrollmentApi.isActive(grade.getStudentId(), courseId)) {
            throw new BusinessException(ErrorCode.GRADE_ENROLLMENT_INACTIVE,
                    "选课已失效,不能录入成绩: gradeId=" + grade.getId());
        }
    }

    /**
     * 分项模式解析(E-12):四分项全项必填(6011),各分项 0~100(6011),
     * 实验分项仅教师可写(6012,管理员代录走单列总分、实验列锁定留空),
     * 按课程比例加权计算总评并四舍五入取整;比例取课程级配置,未配置回落 DEFAULT 默认模板。
     */
    private BigDecimal resolveComponentScore(BatchGradeItem item, CurrentUserDto user, String courseNo) {
        if (item.score() != null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "gradeId=" + item.gradeId() + " 总评与分项不能同时提供");
        }
        if (STATUS_ABSENT.equals(item.status()) || STATUS_DEFERRED.equals(item.status())) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "gradeId=" + item.gradeId() + " 缺考/缓考标记不能与分项同时提供");
        }
        if (!item.hasAllComponents()) {
            throw new BusinessException(ErrorCode.GRADE_COMPONENT_INVALID,
                    "gradeId=" + item.gradeId() + " 分项不完整,作业/平时/实验/期末四项均需提供");
        }
        if (user.role() != Role.TEACHER) {
            throw new BusinessException(ErrorCode.GRADE_EXPERIMENT_TEACHER_ONLY,
                    "实验成绩仅教师可写: gradeId=" + item.gradeId());
        }
        checkComponentRange(item.homeworkScore(), "作业", item.gradeId());
        checkComponentRange(item.routineScore(), "平时", item.gradeId());
        checkComponentRange(item.experimentScore(), "实验", item.gradeId());
        checkComponentRange(item.finalScore(), "期末", item.gradeId());
        GradeRatio ratio = gradeRatioRepository.findById(courseNo)
                .or(() -> gradeRatioRepository.findById(GradeRatio.DEFAULT_TEMPLATE_ID))
                .orElseThrow(() -> new BusinessException(ErrorCode.GRADE_COMPONENT_INVALID,
                        "课程比例与默认模板均未配置,无法计算加权总评: courseNo=" + courseNo));
        return item.homeworkScore().multiply(ratio.getHomeworkWeight())
                .add(item.routineScore().multiply(ratio.getRoutineWeight()))
                .add(item.experimentScore().multiply(ratio.getExperimentWeight()))
                .add(item.finalScore().multiply(ratio.getFinalWeight()))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP)
                .setScale(0, RoundingMode.HALF_UP);
    }

    /** 单个分项 0~100 越界校验(6011) */
    private void checkComponentRange(BigDecimal component, String label, String gradeIdLabel) {
        if (component.compareTo(MIN_SCORE) < 0 || component.compareTo(MAX_SCORE) > 0) {
            throw new BusinessException(ErrorCode.GRADE_COMPONENT_INVALID,
                    label + "分项必须在 0~100 之间: gradeId=" + gradeIdLabel);
        }
    }

    /** 分项模式:四分项写入实体 */
    private void applyComponents(Grade grade, BatchGradeItem item) {
        grade.setHomeworkScore(item.homeworkScore());
        grade.setRoutineScore(item.routineScore());
        grade.setExperimentScore(item.experimentScore());
        grade.setFinalScore(item.finalScore());
    }

    /** 单列总分/缺考/缓考:清空四分项列,防止残留历史分项 */
    private void clearComponents(Grade grade) {
        grade.setHomeworkScore(null);
        grade.setRoutineScore(null);
        grade.setExperimentScore(null);
        grade.setFinalScore(null);
    }

    /**
     * 解析条目成绩:score 与 缺考/缓考 互斥(9000);范围 0~100(6001)。
     * 版本校验:updatedAt 与库内 updated_at 不一致(6004),避免覆盖他人修改。
     */
    private BigDecimal resolveScore(BatchGradeItem item) {
        if (item.updatedAt() == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "gradeId=" + item.gradeId() + " 缺少 updatedAt 版本");
        }
        return checkScoreAndMutex(item.score(), item.status(), item.gradeId());
    }

    /** 成绩范围与"缺考/缓考标记互斥"校验,教师批量保存与管理员修改共用 */
    private BigDecimal checkScoreAndMutex(BigDecimal score, String status, String gradeIdLabel) {
        if (score != null) {
            if (STATUS_ABSENT.equals(status) || STATUS_DEFERRED.equals(status)) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "gradeId=" + gradeIdLabel + " 不能同时提供成绩与" + status + "标记");
            }
            if (score.compareTo(MIN_SCORE) < 0 || score.compareTo(MAX_SCORE) > 0) {
                throw new BusinessException(ErrorCode.GRADE_SCORE_OUT_OF_RANGE,
                        "成绩必须在 0~100 之间: gradeId=" + gradeIdLabel);
            }
        }
        return score;
    }

    /**
     * 解析条目状态:缺考/缓考显式标记;提供 score 则已录入;非法标记拒绝;二者皆无视为参数错误。
     */
    private String resolveStatus(BatchGradeItem item, BigDecimal score) {
        return resolveStatusFor(score, item.status(), item.gradeId());
    }

    /** 状态解析:缺考/缓考显式标记;提供 score 则已录入;非法标记拒绝;二者皆无视为参数错误 */
    private String resolveStatusFor(BigDecimal score, String status, String gradeIdLabel) {
        if (STATUS_ABSENT.equals(status) || STATUS_DEFERRED.equals(status)) {
            return status;
        }
        if (status != null && !status.isBlank() && GradeStatus.fromLabel(status.trim()) == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "gradeId=" + gradeIdLabel + " 状态标记非法: " + status);
        }
        if (score != null) {
            return STATUS_ENTERED;
        }
        throw new BusinessException(ErrorCode.PARAM_INVALID,
                "gradeId=" + gradeIdLabel + " 成绩或状态标记至少提供一项");
    }

    /** 名单条目组装(E-14 分项透出) */
    private GradeRosterItemDto toItem(EnrollmentStudentDto student, Grade grade) {
        if (grade == null) {
            return new GradeRosterItemDto(student.enrollmentId(), null, student.studentId(),
                    student.studentNo(), student.studentName(), student.className(),
                    null, GradeStatus.PENDING.label(), false, null,
                    null, null, null, null);
        }
        return new GradeRosterItemDto(student.enrollmentId(), String.valueOf(grade.getId()),
                student.studentId(), student.studentNo(), student.studentName(), student.className(),
                grade.getScore(), grade.getStatus(), grade.getPublishedAt() != null, grade.getUpdatedAt(),
                grade.getHomeworkScore(), grade.getRoutineScore(),
                grade.getExperimentScore(), grade.getFinalScore());
    }

    private EnrollmentApi requireEnrollmentApi() {
        EnrollmentApi enrollmentApi = enrollmentApiProvider.getIfAvailable();
        if (enrollmentApi == null) {
            throw new IllegalStateException("EnrollmentApi 实现尚未交付(D-05),成绩名单与批量保存暂不可用");
        }
        return enrollmentApi;
    }
}
