package com.fjut.jw.shared.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "新密码不能为空")
        @Size(max = 100, message = "新密码长度不能超过100")
        String newPassword
) {
}
