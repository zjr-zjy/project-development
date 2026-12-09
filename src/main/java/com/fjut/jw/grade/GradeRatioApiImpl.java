package com.fjut.jw.grade;

import com.fjut.jw.grade.internal.application.GradeRatioService;
import com.fjut.jw.shared.security.CurrentUserDto;
import org.springframework.stereotype.Component;

/**
 * GradeRatioApi 实现(E-11):委托 grade 模块内部 GradeRatioService,
 * 按模块边界约定对模块外仅暴露本接口与两个公开 DTO。
 */
@Component
public class GradeRatioApiImpl implements GradeRatioApi {

    private final GradeRatioService gradeRatioService;

    public GradeRatioApiImpl(GradeRatioService gradeRatioService) {
        this.gradeRatioService = gradeRatioService;
    }

    @Override
    public GradeRatioViewDto setCourseRatio(Long courseId, GradeRatioWeights weights, CurrentUserDto user) {
        return gradeRatioService.setCourseRatio(courseId, weights, user);
    }

    @Override
    public GradeRatioViewDto setDefaultRatio(GradeRatioWeights weights, CurrentUserDto user) {
        return gradeRatioService.setDefaultRatio(weights, user);
    }

    @Override
    public GradeRatioViewDto getEffectiveRatio(Long courseId) {
        return gradeRatioService.getEffectiveRatio(courseId);
    }

    @Override
    public GradeRatioViewDto getDefaultRatio() {
        return gradeRatioService.getDefaultRatio();
    }
}
