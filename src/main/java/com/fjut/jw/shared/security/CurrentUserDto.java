package com.fjut.jw.shared.security;

/**
 * 当前登录用户信息(公开 DTO,不暴露实体)。
 */
public record CurrentUserDto(
        Long userId,
        String username,
        String displayName,
        Role role,
        /** 关联学生/教师主键,管理员为空 */
        Long refId
) {
}
