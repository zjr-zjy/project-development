package com.fjut.jw.shared.internal.application;

import com.fjut.jw.shared.audit.AuditApi;
import com.fjut.jw.shared.audit.AuditCommand;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.internal.web.dto.AccountDto;
import com.fjut.jw.shared.internal.web.dto.CreateAccountRequest;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 管理员账户管理(FR-AUTH-05):分页查询、创建管理员账户、启用/禁用、重置密码。
 * 学生/教师账户由角色 B 通过 AccountApi 创建,这里只处理管理员账户。
 */
@Service
public class AccountService {

    private final UserAccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditApi auditApi;
    private final CurrentUserService currentUserService;

    public AccountService(UserAccountRepository accountRepository,
                          PasswordEncoder passwordEncoder,
                          AuditApi auditApi,
                          CurrentUserService currentUserService) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditApi = auditApi;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public PageResult<AccountDto> list(String role, String keyword, Integer status, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = size < 1 ? 10 : Math.min(size, 100);
        Role roleFilter = parseRoleOrNull(role);
        String keywordFilter = keyword == null || keyword.isBlank() ? null : keyword.trim();

        Specification<UserAccount> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (roleFilter != null) {
                predicates.add(cb.equal(root.get("role"), roleFilter));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (keywordFilter != null) {
                String like = "%" + keywordFilter + "%";
                predicates.add(cb.or(
                        cb.like(root.get("username"), like),
                        cb.like(root.get("displayName"), like)));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<UserAccount> result = accountRepository.findAll(spec,
                PageRequest.of(safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "id")));
        return PageResult.of(result.map(AccountDto::of));
    }

    @Transactional
    public Long createAdmin(CreateAccountRequest request) {
        Role role = parseRole(request.role());
        if (role != Role.ADMIN) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "管理员账户管理只能创建 ADMIN 类型账户");
        }
        if (!AuthService.isValidPassword(request.password())) {
            throw new BusinessException(ErrorCode.PASSWORD_INVALID);
        }
        if (accountRepository.existsByUsername(request.username())) {
            throw new BusinessException(ErrorCode.USERNAME_EXISTS);
        }
        UserAccount account = new UserAccount();
        account.setUsername(request.username());
        account.setPasswordHash(passwordEncoder.encode(request.password()));
        account.setRole(Role.ADMIN);
        account.setDisplayName(request.displayName() == null || request.displayName().isBlank()
                ? request.username() : request.displayName());
        account.setStatus(1);
        UserAccount saved = accountRepository.save(account);

        audit("ACCOUNT_CREATE", saved.getId(), "SUCCESS", "创建管理员账户: " + saved.getUsername());
        return saved.getId();
    }

    @Transactional
    public void updateStatus(Long accountId, int status, String reason) {
        UserAccount account = findAccount(accountId);
        if (status == 0 && currentUserService.currentUser().userId().equals(accountId)) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "不能禁用当前登录账户");
        }
        account.setStatus(status);
        accountRepository.save(account);
        String action = status == 1 ? "ACCOUNT_ENABLE" : "ACCOUNT_DISABLE";
        audit(action, accountId, "SUCCESS", reason == null || reason.isBlank() ? null : reason);
    }

    @Transactional
    public void resetPassword(Long accountId, String newPassword) {
        if (!AuthService.isValidPassword(newPassword)) {
            throw new BusinessException(ErrorCode.PASSWORD_INVALID);
        }
        UserAccount account = findAccount(accountId);
        account.setPasswordHash(passwordEncoder.encode(newPassword));
        account.setFailedCount(0);
        account.setLockedUntil(null);
        accountRepository.save(account);
        audit("PASSWORD_RESET", accountId, "SUCCESS", "重置账户密码: " + account.getUsername());
    }

    private UserAccount findAccount(Long accountId) {
        return accountRepository.findById(accountId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID, "账户不存在"));
    }

    private Role parseRole(String role) {
        try {
            return Role.valueOf(role.trim().toUpperCase());
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "角色只能是 ADMIN/TEACHER/STUDENT");
        }
    }

    private Role parseRoleOrNull(String role) {
        return role == null || role.isBlank() ? null : parseRole(role);
    }

    private void audit(String action, Long objectId, String result, String detail) {
        Long operatorId = null;
        try {
            operatorId = currentUserService.currentUser().userId();
        } catch (Exception ignored) {
            // 理论上不会发生:接口已要求管理员登录
        }
        auditApi.record(new AuditCommand(operatorId, action, "USER_ACCOUNT", objectId, result, detail, null));
    }
}
