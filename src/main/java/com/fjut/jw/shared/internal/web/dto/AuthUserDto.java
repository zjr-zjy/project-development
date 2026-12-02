package com.fjut.jw.shared.internal.web.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;

import java.util.List;

/**
 * 登录/当前用户响应:{ userId, username, displayName, role, menus }。
 * userId 为 Long 主键,统一序列化为字符串。
 */
public record AuthUserDto(
        @JsonSerialize(using = ToStringSerializer.class)
        Long userId,
        String username,
        String displayName,
        Role role,
        List<String> menus
) {
    public static AuthUserDto of(CurrentUserDto user, List<String> menus) {
        return new AuthUserDto(user.userId(), user.username(), user.displayName(), user.role(), menus);
    }
}
