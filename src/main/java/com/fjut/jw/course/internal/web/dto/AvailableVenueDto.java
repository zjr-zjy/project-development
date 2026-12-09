package com.fjut.jw.course.internal.web.dto;

/**
 * 空教室查询项(FR-A2-C07,C-13):场地全集减去该时段已排课占用的可用场地;
 * 只含"可用"状态场地,支持校区/楼栋/类型/容量筛选。
 */
public record AvailableVenueDto(
        String venueId,
        String venueName,
        String campus,
        String buildingCode,
        String venueType,
        Integer capacity) {
}
