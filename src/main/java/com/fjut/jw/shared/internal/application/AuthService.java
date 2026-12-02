package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.audit.AuditCommand;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.CurrentUserDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 认证流程:登录(锁定策略)、登出、修改密码。
 * 规则:连续失败 5 次锁定 15 分钟,锁定期间不校验密码;登录成功重建 Session 防会话固定。
 */
@Service
public class AuthService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final UserAccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final LoginFailureHandler failureHandler;

    public AuthService(UserAccountRepository accountRepository,
                       PasswordEncoder passwordEncoder,
                       AuditService auditService,
                       LoginFailureHandler failureHandler) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.failureHandler = failureHandler;
    }

    /**
     * 密码复杂度:8-20 位,必须同时包含字母和数字(错误码 1007)。
     */
    public static boolean isValidPassword(String password) {
        if (password == null || password.length() < 8 || password.length() > 20) {
            return false;
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (char c : password.toCharArray()) {
            if (Character.isLetter(c)) {
                hasLetter = true;
            } else if (Character.isDigit(c)) {
                hasDigit = true;
            }
        }
        return hasLetter && hasDigit;
    }

    @Transactional
    public CurrentUserDto login(String username, String password, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        UserAccount account = accountRepository.findByUsername(username)
                .orElseThrow(() -> {
                    auditLoginFailure(null, username, ip, "账号不存在");
                    return new BusinessException(ErrorCode.USERNAME_OR_PASSWORD_ERROR);
                });

        if (account.getStatus() == 0) {
            auditLoginFailure(account.getId(), username, ip, "账户已禁用");
            throw new BusinessException(ErrorCode.ACCOUNT_DISABLED);
        }

        LocalDateTime now = LocalDateTime.now();
        if (account.getLockedUntil() != null && account.getLockedUntil().isAfter(now)) {
            long minutes = Duration.between(now, account.getLockedUntil()).toMinutes() + 1;
            // 锁定期间不校验密码,避免通过响应时间侧信道推断账号状态
            throw new BusinessException(ErrorCode.ACCOUNT_LOCKED, "账户已锁定,请在 " + minutes + " 分钟后重试");
        }

        if (!passwordEncoder.matches(password, account.getPasswordHash())) {
            // 独立事务提交失败计数:主事务随后因异常回滚,计数与锁定必须保留
            LoginFailureHandler.LoginFailureResult result = failureHandler.recordFailure(account.getId());
            if (result.locked()) {
                auditLoginFailure(account.getId(), username, ip, "连续失败 " + MAX_FAILURES + " 次,锁定 " + LOCK_DURATION.toMinutes() + " 分钟");
                throw new BusinessException(ErrorCode.ACCOUNT_LOCKED, "连续失败 " + MAX_FAILURES + " 次,账户已锁定 15 分钟");
            }
            auditLoginFailure(account.getId(), username, ip, "密码错误(第 " + result.attempts() + " 次)");
            throw new BusinessException(ErrorCode.USERNAME_OR_PASSWORD_ERROR);
        }

        account.setFailedCount(0);
        account.setLockedUntil(null);
        account.setLastLoginAt(now);
        accountRepository.save(account);

        CurrentUserDto user = toDto(account);
        // 登录成功重建 Session,防止会话固定攻击
        HttpSession oldSession = request.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }
        HttpSession newSession = request.getSession(true);
        var authentication = new UsernamePasswordAuthenticationToken(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        newSession.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        auditService.record(new AuditCommand(account.getId(), "LOGIN", "USER_ACCOUNT",
                account.getId(), "SUCCESS", null, ip));
        return user;
    }

    @Transactional
    public void logout(HttpServletRequest request) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CurrentUserDto user) {
            auditService.record(new AuditCommand(user.userId(), "LOGOUT", "USER_ACCOUNT",
                    user.userId(), "SUCCESS", null, request.getRemoteAddr()));
        }
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    @Transactional
    public void changePassword(CurrentUserDto user, String oldPassword, String newPassword,
                               String confirmPassword, HttpServletRequest request) {
        if (!newPassword.equals(confirmPassword)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "两次输入的新密码不一致");
        }
        if (!isValidPassword(newPassword)) {
            throw new BusinessException(ErrorCode.PASSWORD_INVALID);
        }
        UserAccount account = accountRepository.findById(user.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHORIZED));
        if (!passwordEncoder.matches(oldPassword, account.getPasswordHash())) {
            auditService.record(new AuditCommand(account.getId(), "PASSWORD_CHANGE", "USER_ACCOUNT",
                    account.getId(), "FAIL", "原密码错误", request.getRemoteAddr()));
            throw new BusinessException(ErrorCode.OLD_PASSWORD_ERROR);
        }
        account.setPasswordHash(passwordEncoder.encode(newPassword));
        account.setFailedCount(0);
        account.setLockedUntil(null);
        accountRepository.save(account);
        auditService.record(new AuditCommand(account.getId(), "PASSWORD_CHANGE", "USER_ACCOUNT",
                account.getId(), "SUCCESS", null, request.getRemoteAddr()));
    }

    public CurrentUserDto toDto(UserAccount account) {
        String displayName = account.getDisplayName() != null ? account.getDisplayName() : account.getUsername();
        return new CurrentUserDto(account.getId(), account.getUsername(), displayName,
                account.getRole(), account.getRefId());
    }

    private void auditLoginFailure(Long accountId, String username, String ip, String detail) {
        auditService.record(new AuditCommand(accountId, "LOGIN_FAIL", "USER_ACCOUNT",
                accountId, "FAIL", "用户名: " + username + "," + detail, ip));
    }
}
