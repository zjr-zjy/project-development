/**
 * grade 模块:成绩录入、发布、查询、统计(角色 E 主责)。
 * 允许依赖 shared、enrollment、course(E-04 录入按课程归属校验,任务书协作约定:通过 CourseApi 读取课程信息)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "enrollment", "course"}
)
package com.fjut.jw.grade;
