/**
 * application 模块(二期新增第七模块,A-11 纳入 Modulith 边界校验):
 * 六类申请统一审批工作流、附件管理、点名册(角色 D 主责)。
 * 基线允许依赖 shared;实现过程中如需引用其他模块公开 API,
 * 按协作约定先更新接口约定再增补本声明(参照 grade 模块增补先例)。
 */
@org.springframework.modulith.ApplicationModule(
        allowedDependencies = {"shared"}
)
package com.fjut.jw.application;
