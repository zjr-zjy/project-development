package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.security.Role;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 角色菜单静态配置。菜单只控制前端展示,接口权限由 Spring Security 独立配置(两者共用 Role 定义)。
 * 业务模块页面由对应角色后续实现,菜单 key 与前端路由一致。
 */
@Service
public class MenuService {

    private static final List<String> ADMIN_MENUS = List.of(
            "admin-users", "admin-students", "admin-teachers", "admin-courses",
            "admin-enrollments", "admin-grades", "admin-grade-statistics");
    private static final List<String> TEACHER_MENUS = List.of("my-courses", "grade-input");
    private static final List<String> STUDENT_MENUS = List.of("my-courses", "my-grades");

    public List<String> menusFor(Role role) {
        return switch (role) {
            case ADMIN -> ADMIN_MENUS;
            case TEACHER -> TEACHER_MENUS;
            case STUDENT -> STUDENT_MENUS;
        };
    }

    /** 各角色登录后默认首页路由 */
    public String homePath(Role role) {
        return switch (role) {
            case ADMIN -> "/admin/users";
            case TEACHER, STUDENT -> "/my-courses";
        };
    }
}
