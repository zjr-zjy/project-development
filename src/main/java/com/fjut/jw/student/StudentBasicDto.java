package com.fjut.jw.student;

/**
 * 学生基本信息(B-01 接口桩 DTO,字段即契约)。
 * 供选课名单、成绩单与班级统计使用,不含手机号等敏感字段。
 *
 * @param studentNo 学号
 * @param name      姓名
 * @param className 班级
 * @param major     专业
 */
public record StudentBasicDto(String studentNo, String name, String className, String major) {
}
