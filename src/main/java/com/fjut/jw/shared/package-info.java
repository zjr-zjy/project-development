/**
 * shared 模块:系统通用底座(统一返回、异常、错误码、认证、账户、审计)。
 * OPEN 类型:对所有模块完全开放,不依赖任何业务模块。
 */
@org.springframework.modulith.ApplicationModule(
        type = org.springframework.modulith.ApplicationModule.Type.OPEN
)
package com.fjut.jw.shared;
