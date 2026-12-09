/**
 * course 模块:课程与开课设置(角色 C 主责)。允许依赖 shared、teacher、student
 * (student 为 B-09 定稿契约方向:SemesterApi 注明供角色 C 学期配置与排课消费,
 * C-09 学期配置接入读取学期起止与周次,C-10 教学班号、C-12 班级课表将按同一契约继续使用)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "teacher", "student"}
)
package com.fjut.jw.course;
