package com.fjut.jw.shared.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "原密码不能为空")
        @Size(max = 100)
        String oldPassword,

        @NotBlank(message = "新密码不能为空")
        @Size(max = 100)
        String newPassword,

        @NotBlank(message = "确认密码不能为空")
        @Size(max = 100)
        String confirmPassword
) {
}
