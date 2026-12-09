package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 新增场地请求(FR-A2-C01,C-08)。
 * 场地编号为唯一入参,名称缺省取编号;校区/楼型/楼层/房间序/场地类型全部由编号与楼栋清单推导,杜绝编号与字段不一致;
 * 编号格式非法由 @Pattern 返回 9000;重复、楼栋不在清单、楼层/房间序超限由服务层预检返回 9000;容量 1~999。
 */
public record VenueCreateRequest(
        @NotBlank
        @Pattern(regexp = "^[GBN][JS]\\d{2}-[1-6]\\d{2}$",
                message = "场地编号格式非法,应为 楼栋号4位+楼层1位+房间序2位,如 GJ01-302")
        String venueId,
        @Size(max = 30, message = "场地名称不能超过 30 字")
        String venueName,
        @NotNull @Positive @Max(999) Integer capacity) {
}
