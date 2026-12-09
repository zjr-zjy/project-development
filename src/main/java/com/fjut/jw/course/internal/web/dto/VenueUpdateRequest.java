package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 编辑场地请求(FR-A2-C01,C-08):场地编号不可修改(不在请求中),校区/楼型/楼层/房间序/场地类型由编号推导不可改;
 * 仅名称(30 字内)与容量(1~999)可改。
 */
public record VenueUpdateRequest(
        @NotBlank @Size(max = 30, message = "场地名称不能超过 30 字") String venueName,
        @NotNull @Positive @Max(999) Integer capacity) {
}
