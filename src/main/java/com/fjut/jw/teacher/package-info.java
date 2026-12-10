/**
 * teacher 模块:教师档案管理(角色 B 主责)。
 * 二期 B-12 起依赖 student 公开 API(CollegeApi 校验学院归属与工号学院位)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "student"}
)
package com.fjut.jw.teacher;
