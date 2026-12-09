/**
 * application 模块(二期新增第七模块,A-11 纳入 Modulith 边界校验):
 * 六类申请统一审批工作流、附件管理、点名册(角色 D 主责)。
 * 允许依赖 shared、student、teacher:
 * D-10 提交时 X 类面向专业经 MajorApi 校验存在(B-09 协作约定),
 * 申请人教师工号经 TeacherApi.getBasic 由账户 refId 解析(参照 grade 模块增补先例)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared", "student", "teacher"}
)
package com.fjut.jw.application;
