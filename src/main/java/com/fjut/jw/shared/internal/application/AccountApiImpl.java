package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.account.AccountApi;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * AccountApi 实现。createLinkedAccount 在调用方事务内执行(不加新事务),失败随调用方回滚。
 */
@Service
public class AccountApiImpl implements AccountApi {

    private final UserAccountRepository repository;
    private final PasswordEncoder passwordEncoder;

    public AccountApiImpl(UserAccountRepository repository, PasswordEncoder passwordEncoder) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Long createLinkedAccount(String username, Role role, Long refId) {
        if (role == Role.ADMIN) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "关联账户角色只能是 STUDENT 或 TEACHER");
        }
        if (repository.existsByUsername(username)) {
            throw new BusinessException(ErrorCode.USERNAME_EXISTS);
        }
        UserAccount account = new UserAccount();
        account.setUsername(username);
        // 初始密码默认为学号/工号后 6 位,首次登录后由用户自行修改
        account.setPasswordHash(passwordEncoder.encode(initialPassword(username)));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        return repository.save(account).getId();
    }

    @Override
    public void disableByRef(Role role, Long refId) {
        repository.findByRoleAndRefId(role, refId)
                .filter(account -> account.getStatus() == 1)
                .ifPresent(account -> {
                    account.setStatus(0);
                    repository.save(account);
                });
    }

    @Override
    public void resetPassword(Long accountId, String newPassword) {
        if (!AuthService.isValidPassword(newPassword)) {
            throw new BusinessException(ErrorCode.PASSWORD_INVALID);
        }
        UserAccount account = repository.findById(accountId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "账户不存在"));
        account.setPasswordHash(passwordEncoder.encode(newPassword));
        account.setFailedCount(0);
        account.setLockedUntil(null);
        repository.save(account);
    }

    private String initialPassword(String username) {
        int len = username.length();
        return username.substring(Math.max(0, len - 6));
    }
}
