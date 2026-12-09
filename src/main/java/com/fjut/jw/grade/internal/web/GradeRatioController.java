package com.fjut.jw.grade.internal.web;

import com.fjut.jw.grade.GradeRatioApi;
import com.fjut.jw.grade.GradeRatioViewDto;
import com.fjut.jw.grade.GradeRatioWeights;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.security.CurrentUserService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 成绩比例设置接口(E-11,任务书 FR-A2-E01)。
 * PUT 课程比例:教师限本任教课程且录入期开始前(6008),管理员可设全部课程(403/6008/6010/6013 校验链);
 * PUT 默认模板:仅管理员;GET 课程生效比例(课程级优先,DEFAULT 兜底)与默认模板。
 * 设置审计由 @Audited(GRADE_RATIO_SET) 记录。
 */
@RestController
@RequestMapping("/api/grade-ratios")
public class GradeRatioController {

    private final GradeRatioApi gradeRatioApi;
    private final CurrentUserService currentUserService;

    public GradeRatioController(GradeRatioApi gradeRatioApi, CurrentUserService currentUserService) {
        this.gradeRatioApi = gradeRatioApi;
        this.currentUserService = currentUserService;
    }

    /**
     * 设置课程比例(E-11):比例挂课程级,对该课程全部教学班生效;
     * 教师限本任教课程且录入期开始前,管理员可设全部课程;合计≠100 返回 6013,发布后 6010。
     */
    @PutMapping("/course/{courseId}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    @Audited(action = "GRADE_RATIO_SET", objectType = "COURSE", objectId = "#courseId")
    public ApiResponse<GradeRatioViewDto> setCourseRatio(@PathVariable Long courseId,
                                                         @RequestBody GradeRatioWeights weights) {
        return ApiResponse.ok(gradeRatioApi.setCourseRatio(
                courseId, weights, currentUserService.currentUser()));
    }

    /**
     * 设置学校默认模板(E-11):仅管理员,'DEFAULT' 哨兵行兜底全部未配置比例的课程。
     */
    @PutMapping("/default")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "GRADE_RATIO_SET", objectType = "GRADE_RATIO")
    public ApiResponse<GradeRatioViewDto> setDefaultRatio(@RequestBody GradeRatioWeights weights) {
        return ApiResponse.ok(gradeRatioApi.setDefaultRatio(
                weights, currentUserService.currentUser()));
    }

    /**
     * 查询课程生效比例(E-11):课程级优先,'DEFAULT' 模板兜底(fromDefault=true);
     * 教师与管理员可查,前端比例编辑页实时预览加权总评(E-14)依赖本端点。
     */
    @GetMapping("/course/{courseId}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<GradeRatioViewDto> effectiveRatio(@PathVariable Long courseId) {
        return ApiResponse.ok(gradeRatioApi.getEffectiveRatio(courseId));
    }

    /** 查询学校默认模板(E-11) */
    @GetMapping("/default")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<GradeRatioViewDto> defaultRatio() {
        return ApiResponse.ok(gradeRatioApi.getDefaultRatio());
    }
}
