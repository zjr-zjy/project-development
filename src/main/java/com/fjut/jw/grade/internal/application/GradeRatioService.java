package com.fjut.jw.grade.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.grade.GradeRatioViewDto;
import com.fjut.jw.grade.GradeRatioWeights;
import com.fjut.jw.grade.internal.domain.GradeRatio;
import com.fjut.jw.grade.internal.infrastructure.GradeRatioRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * 成绩比例设置(E-11,任务书 FR-A2-E01)。
 * 比例挂课程级(对该课程全部教学班生效),grade_ratio.course_id 存课程号,'DEFAULT' 哨兵行为学校默认模板;
 * 校验链:课程存在(9000)→ 角色与归属(教师限本任教课程 403)→ 教师录入期窗口(6008,录入期开始前)
 * → 发布锁定(locked=1 或存在已发布成绩 6010)→ 权重范围(0~100,9000)→ 合计=100(6013);
 * 管理员可设全部课程与默认模板,不受录入期窗口限制,仅受发布锁定限制。
 * locked 仅随课程成绩首次发布由 GradePublishService 置 1,设置接口永远以未锁定状态落库。
 * 模块外经 GradeRatioApiImpl(grade 根包门面)调用,本服务不直接实现公开接口以避免 bean 歧义。
 */
@Service
public class GradeRatioService {

    /** 权重边界与合计目标 */
    private static final BigDecimal MIN_WEIGHT = BigDecimal.ZERO;
    private static final BigDecimal MAX_WEIGHT = new BigDecimal("100");
    private static final BigDecimal TOTAL = new BigDecimal("100");

    private final CourseApi courseApi;
    private final GradeRatioRepository gradeRatioRepository;
    private final GradeRepository gradeRepository;
    private final GradeEntryPeriodService gradeEntryPeriodService;

    public GradeRatioService(CourseApi courseApi,
                             GradeRatioRepository gradeRatioRepository,
                             GradeRepository gradeRepository,
                             GradeEntryPeriodService gradeEntryPeriodService) {
        this.courseApi = courseApi;
        this.gradeRatioRepository = gradeRatioRepository;
        this.gradeRepository = gradeRepository;
        this.gradeEntryPeriodService = gradeEntryPeriodService;
    }

    @Transactional
    public GradeRatioViewDto setCourseRatio(Long courseId, GradeRatioWeights weights, CurrentUserDto user) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        if (user.role() == Role.TEACHER) {
            if (!course.teacherId().equals(user.refId())) {
                throw new BusinessException(ErrorCode.FORBIDDEN);
            }
            gradeEntryPeriodService.requireBeforeStart(course.semester());
        } else if (user.role() != Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        requireNotLocked(course, "设置");
        validate(weights);
        GradeRatio ratio = gradeRatioRepository.findById(course.courseNo()).orElseGet(GradeRatio::new);
        applyWeights(ratio, course.courseNo(), weights);
        gradeRatioRepository.save(ratio);
        return toView(ratio, false);
    }

    @Transactional
    public GradeRatioViewDto setDefaultRatio(GradeRatioWeights weights, CurrentUserDto user) {
        if (user.role() != Role.ADMIN) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        GradeRatio ratio = gradeRatioRepository.findById(GradeRatio.DEFAULT_TEMPLATE_ID)
                .orElseGet(GradeRatio::new);
        if (Boolean.TRUE.equals(ratio.getLocked())) {
            throw new BusinessException(ErrorCode.GRADE_RATIO_LOCKED);
        }
        validate(weights);
        applyWeights(ratio, GradeRatio.DEFAULT_TEMPLATE_ID, weights);
        gradeRatioRepository.save(ratio);
        return toView(ratio, false);
    }

    @Transactional(readOnly = true)
    public GradeRatioViewDto getEffectiveRatio(Long courseId) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        GradeRatio ratio = gradeRatioRepository.findById(course.courseNo()).orElse(null);
        if (ratio != null) {
            return toView(ratio, false);
        }
        GradeRatio fallback = gradeRatioRepository.findById(GradeRatio.DEFAULT_TEMPLATE_ID).orElse(null);
        return fallback == null ? null : toView(fallback, true);
    }

    @Transactional(readOnly = true)
    public GradeRatioViewDto getDefaultRatio() {
        GradeRatio ratio = gradeRatioRepository.findById(GradeRatio.DEFAULT_TEMPLATE_ID)
                .orElseThrow(() -> new BusinessException(ErrorCode.GRADE_RATIO_SUM_INVALID,
                        "默认模板缺失,请检查 V7006 初始化数据"));
        return toView(ratio, false);
    }

    /** 发布锁定校验:locked=1 或该课程存在已发布成绩均拒绝(6010) */
    private void requireNotLocked(CourseBasicDto course, String action) {
        gradeRatioRepository.findById(course.courseNo())
                .filter(ratio -> Boolean.TRUE.equals(ratio.getLocked()))
                .ifPresent(ratio -> {
                    throw new BusinessException(ErrorCode.GRADE_RATIO_LOCKED,
                            "课程 " + course.courseNo() + " 成绩已发布,比例已锁定," + action
                                    + "需走成绩提交返回申请");
                });
        if (gradeRepository.existsByCourseIdAndPublishedAtIsNotNull(course.courseId())) {
            throw new BusinessException(ErrorCode.GRADE_RATIO_LOCKED,
                    "课程 " + course.courseNo() + " 已存在发布成绩,比例已锁定," + action
                            + "需走成绩提交返回申请");
        }
    }

    /** 权重校验:四项均必填且 0~100(9000),合计=100(6013) */
    private void validate(GradeRatioWeights weights) {
        if (weights == null || weights.homeworkWeight() == null || weights.routineWeight() == null
                || weights.experimentWeight() == null || weights.finalWeight() == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "四项权重均必填");
        }
        checkRange(weights.homeworkWeight(), "作业");
        checkRange(weights.routineWeight(), "平时");
        checkRange(weights.experimentWeight(), "实验");
        checkRange(weights.finalWeight(), "期末");
        BigDecimal sum = weights.homeworkWeight().add(weights.routineWeight())
                .add(weights.experimentWeight()).add(weights.finalWeight());
        if (sum.compareTo(TOTAL) != 0) {
            throw new BusinessException(ErrorCode.GRADE_RATIO_SUM_INVALID,
                    "比例合计不等于 100(当前 " + sum.stripTrailingZeros().toPlainString() + ")");
        }
    }

    /** 单项权重 0~100,越界按参数校验失败(9000)处理 */
    private void checkRange(BigDecimal weight, String label) {
        if (weight.compareTo(MIN_WEIGHT) < 0 || weight.compareTo(MAX_WEIGHT) > 0) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, label + "权重必须在 0~100 之间");
        }
    }

    private void applyWeights(GradeRatio ratio, String courseId, GradeRatioWeights weights) {
        ratio.setCourseId(courseId);
        ratio.setHomeworkWeight(weights.homeworkWeight());
        ratio.setRoutineWeight(weights.routineWeight());
        ratio.setExperimentWeight(weights.experimentWeight());
        ratio.setFinalWeight(weights.finalWeight());
        ratio.setLocked(Boolean.FALSE);
    }

    private GradeRatioViewDto toView(GradeRatio ratio, boolean fromDefault) {
        String courseNo = GradeRatio.DEFAULT_TEMPLATE_ID.equals(ratio.getCourseId())
                ? null : ratio.getCourseId();
        return new GradeRatioViewDto(courseNo, ratio.getHomeworkWeight(), ratio.getRoutineWeight(),
                ratio.getExperimentWeight(), ratio.getFinalWeight(),
                Boolean.TRUE.equals(ratio.getLocked()), fromDefault);
    }
}
