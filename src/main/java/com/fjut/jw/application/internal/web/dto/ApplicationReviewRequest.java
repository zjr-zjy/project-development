package com.fjut.jw.application.internal.web.dto;

/**
 * 审核请求(D-11):action 为 APPROVE 或 REJECT;REJECT 时 reason 必填(驳回原因)。
 */
public record ApplicationReviewRequest(
        String action,
        String reason
) {
}
