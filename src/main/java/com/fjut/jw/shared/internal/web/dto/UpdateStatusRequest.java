package com.fjut.jw.shared.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateStatusRequest(
        @NotNull(message = "状态不能为空")
        @Min(value = 0, message = "状态只能是0或1")
        @Max(value = 1, message = "状态只能是0或1")
        Integer status,

        @Size(max = 200, message = "原因长度不能超过200")
        String reason
) {
}
