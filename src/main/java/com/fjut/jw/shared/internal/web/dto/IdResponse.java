package com.fjut.jw.shared.internal.web.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

/**
 * 创建类接口的统一响应:{ id }(字符串)。
 */
public record IdResponse(
        @JsonSerialize(using = ToStringSerializer.class)
        Long id
) {
}
