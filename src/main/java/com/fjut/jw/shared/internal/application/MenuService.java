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

    /**
     * 二期菜单扩展(A-15):申请中心教师/学生均开放(2026-12-12 管理员拍板扩展:学生可发起
     * Y 场地预约/C 场地撤销/M 个人信息修改三类,管理员无申请入口);
     * 申请审核仅管理员(D-13 审核台);场地管理/排课管理/主数据仅管理员;
     * 课表学生教师各一入口(三视角 C-12)。
     */
    private static final List<String> ADMIN_MENUS = List.of(
            "admin-users", "admin-students", "admin-teachers", "admin-courses",
            "admin-enrollments", "admin-grades", "admin-grade-statistics",
            "venue-admin", "schedule-admin", "admin-application-review", "master-data",
            "admin-audit-logs");
    private static final List<String> TEACHER_MENUS = List.of(
            "my-courses", "grade-input", "application-center", "my-timetable");
    private static final List<String> STUDENT_MENUS = List.of(
            "my-courses", "my-grades", "my-timetable", "application-center");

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
