package com.fjut.jw.shared.internal.web.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.security.Role;

import java.time.LocalDateTime;

/**
 * 账户列表项。不返回密码摘要;Long 主键按字符串返回。
 */
public record AccountDto(
        @JsonSerialize(using = ToStringSerializer.class)
        Long id,
        String username,
        String displayName,
        Role role,
        @JsonSerialize(using = ToStringSerializer.class)
        Long refId,
        Integer status,
        LocalDateTime lastLoginAt
) {
    public static AccountDto of(UserAccount account) {
        String displayName = account.getDisplayName() != null
                ? account.getDisplayName() : account.getUsername();
        return new AccountDto(account.getId(), account.getUsername(), displayName,
                account.getRole(), account.getRefId(), account.getStatus(), account.getLastLoginAt());
    }
}
