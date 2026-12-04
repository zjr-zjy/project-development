package com.fjut.jw.enrollment.internal.web.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 提交选课请求(FR-ENR-02)。
 * 学生身份由服务端会话确定,不接受请求体传入 studentId;防重复提交由唯一约束兜底。
 */
public record EnrollRequest(@NotNull Long courseId) {
}
