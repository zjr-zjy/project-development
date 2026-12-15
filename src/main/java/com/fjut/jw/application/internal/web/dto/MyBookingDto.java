package com.fjut.jw.application.internal.web.dto;

/**
 * 我的场地占用行(D-13 走查补齐):C 类场地撤销申请的选择数据源。
 * bookingId 为 venue_booking 主键,按 LA-01 契约以字符串形式暴露(公开 DTO 的 Long 主键一律 String);
 * 仅返回本人 Y 类申请产生的 ACTIVE 占用,已撤销(CANCELLED)不返回。
 */
public record MyBookingDto(
        String bookingId,
        String appId,
        String venueId,
        String bookDate,
        Integer startPeriod,
        Integer endPeriod) {
}
