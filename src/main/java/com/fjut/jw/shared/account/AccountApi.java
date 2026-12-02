package com.fjut.jw.shared.account;

import com.fjut.jw.shared.security.Role;

/**
 * 账户管理公开 API。角色 B 在学生/教师档案创建、状态变更时调用;
 * 参数与返回值均为公开类型,不暴露 JPA 实体。
 */
public interface AccountApi {

    /**
     * 创建与学生/教师关联的登录账户(在调用方事务内执行)。
     *
     * @param username 登录名(学生用学号、教师用工号)
     * @param role     仅限 STUDENT 或 TEACHER
     * @param refId    学生/教师记录主键
     * @return 新账户主键
     * @throws com.fjut.jw.shared.common.BusinessException 用户名重复时抛 1008,调用方事务随异常回滚
     */
    Long createLinkedAccount(String username, Role role, Long refId);

    /**
     * 按角色与关联记录禁用账户(退学/毕业时调用)。记录不存在时静默返回。
     */
    void disableByRef(Role role, Long refId);

    /**
     * 重置指定账户密码:校验密码复杂度,更新 BCrypt 摘要并清除锁定。
     */
    void resetPassword(Long accountId, String newPassword);
}
