package com.fjut.jw.shared.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank(message = "用户名不能为空")
        @Size(max = 50, message = "用户名长度不能超过50")
        String username,

        @NotBlank(message = "密码不能为空")
        @Size(max = 100, message = "密码长度不能超过100")
        String password,

        @Size(max = 50, message = "显示名长度不能超过50")
        String displayName,

        @NotBlank(message = "角色不能为空")
        String role
) {
}
