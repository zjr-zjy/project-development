package com.fjut.jw.shared.internal.web;

import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.internal.application.AccountService;
import com.fjut.jw.shared.internal.web.dto.AccountDto;
import com.fjut.jw.shared.internal.web.dto.CreateAccountRequest;
import com.fjut.jw.shared.internal.web.dto.IdResponse;
import com.fjut.jw.shared.internal.web.dto.ResetPasswordRequest;
import com.fjut.jw.shared.internal.web.dto.UpdateStatusRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员账户管理接口(FR-AUTH-05)。
 * 权限:URL 规则 /api/admin/** + 类级 @PreAuthorize,双重校验。
 */
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public ApiResponse<PageResult<AccountDto>> list(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(accountService.list(role, keyword, status, page, size));
    }

    @PostMapping
    @Audited(action = "ACCOUNT_CREATE", objectType = "USER_ACCOUNT")
    public ApiResponse<IdResponse> create(@Valid @RequestBody CreateAccountRequest request) {
        return ApiResponse.ok(new IdResponse(accountService.createAdmin(request)));
    }

    @PatchMapping("/{id}/status")
    @Audited(action = "ACCOUNT_STATUS_CHANGE", objectType = "USER_ACCOUNT", objectId = "#id")
    public ApiResponse<Void> updateStatus(@PathVariable Long id,
                                          @Valid @RequestBody UpdateStatusRequest request) {
        accountService.updateStatus(id, request.status(), request.reason());
        return ApiResponse.ok();
    }

    @PostMapping("/{id}/reset-password")
    @Audited(action = "PASSWORD_RESET", objectType = "USER_ACCOUNT", objectId = "#id")
    public ApiResponse<Void> resetPassword(@PathVariable Long id,
                                           @Valid @RequestBody ResetPasswordRequest request) {
        accountService.resetPassword(id, request.newPassword());
        return ApiResponse.ok();
    }
}
