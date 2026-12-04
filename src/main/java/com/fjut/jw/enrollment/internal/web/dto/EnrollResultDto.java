package com.fjut.jw.enrollment.internal.web.dto;

/**
 * 选课结果(FR-ENR-02):返回选课记录 ID 与最新课程余量,前端据此刷新列表。
 * Long 主键统一按字符串返回,避免前端精度丢失(见 LA-01 接口规范)。
 *
 * @param enrollmentId 选课记录主键(字符串)
 * @param status       选课状态,成功时为"已选"
 * @param remaining    选课后的课程余量
 */
public record EnrollResultDto(String enrollmentId, String status, Integer remaining) {
}
