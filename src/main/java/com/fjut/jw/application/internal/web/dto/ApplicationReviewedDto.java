package com.fjut.jw.application.internal.web.dto;

/**
 * 审核完成返回(D-11):状态与审核人;驳回时含原因。
 */
public record ApplicationReviewedDto(
        String appId,
        String type,
        String status,
        String reviewerId,
        String rejectReason
) {
}
