package com.fjut.jw.shared.audit;

/**
 * 审计日志公开 API。全部模块在关键操作(登录、账户变更、基础数据变更、成绩修改与发布等)处调用。
 * 审计写入使用独立事务:主业务失败时仍保留失败记录;审计失败只记录应用日志,不影响主流程返回。
 */
public interface AuditApi {

    /**
     * 写入一条审计日志(独立事务,调用方事务回滚不影响审计落库)。
     */
    void record(AuditCommand command);
}
