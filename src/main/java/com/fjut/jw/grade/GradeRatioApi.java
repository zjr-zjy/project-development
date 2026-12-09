package com.fjut.jw.grade;

import com.fjut.jw.shared.security.CurrentUserDto;

/**
 * 成绩比例设置公开 API(角色 E,E-11,任务书 1.5 对外公开组件)。
 * 比例挂课程级(对该课程全部教学班生效):教师限本任教课程且录入期开始前;
 * 管理员可设全部课程与学校默认模板('DEFAULT' 哨兵行);该课程成绩发布后修改返回 6010。
 * 主要使用方:教师/管理员(经 REST 端点),D-11 成绩返回申请可引用。
 */
public interface GradeRatioApi {

    /** 设置课程比例:教师限本任教课程且录入期开始前(6008),管理员不限;发布后 6010;合计≠100 返回 6013 */
    GradeRatioViewDto setCourseRatio(Long courseId, GradeRatioWeights weights, CurrentUserDto user);

    /** 设置学校默认模板('DEFAULT' 哨兵行):仅管理员 */
    GradeRatioViewDto setDefaultRatio(GradeRatioWeights weights, CurrentUserDto user);

    /** 查询课程生效比例:课程级优先,'DEFAULT' 模板兜底(fromDefault=true) */
    GradeRatioViewDto getEffectiveRatio(Long courseId);

    /** 查询学校默认模板 */
    GradeRatioViewDto getDefaultRatio();
}
