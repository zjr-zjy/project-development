/**
 * course 模块:课程与开课设置(角色 C 主责)。允许依赖 shared、teacher、student。
 * (student 为 B-09 定稿契约方向:SemesterApi 注明供角色 C 学期配置与排课消费,
 * C-09 学期配置接入读取学期起止与周次,C-10 教学班号、C-12 班级课表按同一契约继续使用;
 * 学生课表的选课数据经 shared.ports.EnrollmentQueryPort 读取(与一期 EnrollmentStatsPort 同一
 * 解环先例):course 声明依赖、enrollment 实现,避免 course↔enrollment 模块环依赖,
 * C-12 起生效,D-11 联调复用同一端口。)
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "teacher", "student"}
)
package com.fjut.jw.course;
