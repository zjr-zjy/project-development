package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 新增课程请求(FR-CRS-01,C-10 扩展)。
 * courseNo 可选:为空时按 K 规则自动生成(K+学院号+性质码+流水号,7 位),此时须指定 collegeId;
 * 填写时与一期口径一致(唯一键"课程编号 + 学期"冲突返回 4001);
 * collegeId/majorId 可选:同时指定时校验存在与归属(9000)并生成教学班号
 * (学期-学院号-专业号-序号,唯一键兜底),不指定则为一期存量形态(教学班号 NULL);
 * 初始状态为待开放;学分 0.5~10 与学时正整数的范围校验在服务层返回 4005
 * (M3 审查修复:hours 不加 @Positive,避免 Bean Validation 先返回 9000 而令 4005 不可达);
 * 容量为正整数,非法值由 @Positive 返回 9000;任课教师可用性校验在服务层返回 4004。
 */
public record CourseCreateRequest(
        @Size(max = 20) String courseNo,
        @NotBlank @Size(max = 100) String name,
        @NotNull BigDecimal credits,
        @NotNull Integer hours,
        @NotBlank @Size(max = 20) String category,
        @NotBlank @Size(max = 20) String semester,
        @NotNull @Positive Integer capacity,
        @NotNull Long teacherId,
        Long collegeId,
        Long majorId,
        @Size(max = 2000) String description) {
}
