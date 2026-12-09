package com.fjut.jw.course.internal.web.dto;

/**
 * 场地视图(C-08):列表与详情共用。校区/楼型/楼层/房间序/类型均为编号推导字段,只读展示。
 */
public record VenueDto(String venueId, String venueName, String campus, String buildingCode,
                       String buildingType, Integer floor, Integer roomSeq, String venueType,
                       Integer capacity, String status) {
}
