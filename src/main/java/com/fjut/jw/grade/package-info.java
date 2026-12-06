/**
 * grade 模块:成绩录入、发布、查询、统计(角色 E 主责)。
 * 允许依赖 shared、enrollment、course、student
 * (E-04 录入按课程归属校验,E-06 查询经 StudentApi/CourseApi 组合名单与班级信息,
 * 均为任务书协作约定:通过公开 API 读取课程与学生信息)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "enrollment", "course", "student"}
)
package com.fjut.jw.grade;
