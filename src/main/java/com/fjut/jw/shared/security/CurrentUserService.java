package com.fjut.jw.shared.security;

/**
 * 当前登录用户上下文(公开 API,全部模块可用)。
 * 业务模块做数据级权限校验时,从这里取当前用户及其角色。
 */
public interface CurrentUserService {

    /**
     * 获取当前登录用户。
     *
     * @throws org.springframework.security.core.AuthenticationException 未登录时抛出,最终返回 401
     */
    CurrentUserDto currentUser();

    /**
     * 获取当前登录用户并要求其属于指定角色之一。
     *
     * @param roles 允许的角色列表
     * @throws com.fjut.jw.shared.common.BusinessException 角色不匹配时抛 403 业务异常(错误码 1005)
     */
    CurrentUserDto requireRole(Role... roles);
}
