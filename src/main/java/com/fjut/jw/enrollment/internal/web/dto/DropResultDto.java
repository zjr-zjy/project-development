package com.fjut.jw.enrollment.internal.web.dto;

/**
 * 退课结果(FR-ENR-03):退课成功返回 released=true 与释放名额后的课程余量,前端据此刷新列表。
 * Long 主键统一按字符串返回(见 LA-01 接口规范)。
 *
 * @param enrollmentId 退课的选课记录主键(字符串)
 * @param released     是否成功释放名额
 * @param remaining    退课后的课程余量
 */
public record DropResultDto(String enrollmentId, boolean released, Integer remaining) {
}
