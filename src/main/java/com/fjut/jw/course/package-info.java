/**
 * course 模块:课程与开课设置(角色 C 主责)。允许依赖 shared、teacher。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "teacher"}
)
package com.fjut.jw.course;
