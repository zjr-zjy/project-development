/**
 * enrollment 模块:选课、退课、选课名单(角色 D 主责)。允许依赖 shared、student、course。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "student", "course"}
)
package com.fjut.jw.enrollment;
