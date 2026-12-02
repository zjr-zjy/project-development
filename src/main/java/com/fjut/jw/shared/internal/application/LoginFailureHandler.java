package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 登录失败计数与锁定。独立事务:登录失败抛业务异常导致主事务回滚时,
 * 失败次数与锁定截止时间仍要持久化(服务重启后依然有效)。
 */
@Service
public class LoginFailureHandler {

    private final UserAccountRepository accountRepository;

    public LoginFailureHandler(UserAccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    public record LoginFailureResult(int attempts, boolean locked) {
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public LoginFailureResult recordFailure(Long accountId) {
        UserAccount account = accountRepository.findById(accountId)
                .orElseThrow(() -> new IllegalStateException("账户不存在: " + accountId));
        int count = account.getFailedCount() + 1;
        boolean locked = count >= AuthService.MAX_FAILURES;
        if (locked) {
            account.setLockedUntil(LocalDateTime.now().plus(AuthService.LOCK_DURATION));
            account.setFailedCount(0);
        } else {
            account.setFailedCount(count);
        }
        accountRepository.save(account);
        return new LoginFailureResult(count, locked);
    }
}
