package com.fjut.jw.shared.security;

/**
 * 系统角色。全系统唯一的角色定义,菜单与接口权限均以此为准(角色 A 专项注意事项)。
 */
public enum Role {
    /** 管理员:可访问全部数据与功能 */
    ADMIN,
    /** 教师:只能访问本人任教课程相关数据 */
    TEACHER,
    /** 学生:只能访问本人数据 */
    STUDENT
}
