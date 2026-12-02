/**
 * grade 模块:成绩录入、发布、查询、统计(角色 E 主责)。允许依赖 shared、enrollment。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "enrollment"}
)
package com.fjut.jw.grade;
