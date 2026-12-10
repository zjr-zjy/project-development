package com.fjut.jw.application.internal.web.dto;

import java.time.LocalDateTime;

/**
 * 申请列表条目(D-13):申请中心(教师"我的申请")与审核台(管理员全量)共用,
 * 含 payload 原文(JSON)供前端渲染申请明细。
 */
public record ApplicationListItemDto(
        String appId,
        String type,
        String applicantId,
        String payload,
        String status,
        String reviewerId,
        LocalDateTime reviewTime,
        String rejectReason,
        LocalDateTime createdAt
) {
}
