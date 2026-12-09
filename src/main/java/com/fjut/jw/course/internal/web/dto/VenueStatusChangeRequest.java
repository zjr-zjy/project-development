package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * 场地状态变更请求(C-08):可用/停用;停用场地不可排课与预约(C-11/C-12 按此校验)。
 */
public record VenueStatusChangeRequest(
        @NotBlank @Pattern(regexp = "^(可用|停用)$", message = "场地状态取值须为:可用/停用") String status) {
}
