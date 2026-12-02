package com.fjut.jw.shared.audit;

/**
 * 审计日志写入命令(公开 DTO)。
 */
public record AuditCommand(
        /** 操作人账户主键,登录失败等场景可为空 */
        Long operatorId,
        /** 动作编码,如 LOGIN、LOGIN_FAIL、ACCOUNT_DISABLE、PASSWORD_RESET */
        String action,
        /** 操作对象类型,如 USER_ACCOUNT、STUDENT、COURSE、GRADE */
        String objectType,
        /** 操作对象主键 */
        Long objectId,
        /** 结果:SUCCESS / FAIL */
        String result,
        /** 补充说明,禁止包含明文密码等敏感信息 */
        String detail,
        /** 操作来源 IP */
        String ip
) {
}
