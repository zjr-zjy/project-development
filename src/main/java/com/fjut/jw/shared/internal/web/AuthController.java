package com.fjut.jw.shared.internal.web;

import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.internal.application.AuthService;
import com.fjut.jw.shared.internal.application.MenuService;
import com.fjut.jw.shared.internal.security.CurrentUserServiceImpl;
import com.fjut.jw.shared.internal.web.dto.AuthUserDto;
import com.fjut.jw.shared.internal.web.dto.ChangePasswordRequest;
import com.fjut.jw.shared.internal.web.dto.CsrfTokenDto;
import com.fjut.jw.shared.internal.web.dto.LoginRequest;
import com.fjut.jw.shared.security.CurrentUserDto;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口:登录、登出、当前用户、修改密码(FR-AUTH-01/02/03)。
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final MenuService menuService;
    private final CurrentUserServiceImpl currentUserService;

    public AuthController(AuthService authService, MenuService menuService,
                          CurrentUserServiceImpl currentUserService) {
        this.authService = authService;
        this.menuService = menuService;
        this.currentUserService = currentUserService;
    }

    /**
     * 公开接口:返回 CSRF Token 并触发 XSRF-TOKEN Cookie 下发。
     * 前端登录页加载时调用一次,后续写请求由 axios 自动携带 X-XSRF-TOKEN。
     */
    @GetMapping("/csrf")
    public ApiResponse<CsrfTokenDto> csrf(HttpServletRequest request) {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        return ApiResponse.ok(new CsrfTokenDto(token.getToken(), token.getHeaderName()));
    }

    @PostMapping("/login")
    public ApiResponse<AuthUserDto> login(@Valid @RequestBody LoginRequest request,
                                          HttpServletRequest httpRequest) {
        CurrentUserDto user = authService.login(request.username(), request.password(), httpRequest);
        return ApiResponse.ok(AuthUserDto.of(user, menuService.menusFor(user.role())));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        authService.logout(request);
        return ApiResponse.ok();
    }

    @GetMapping("/me")
    public ApiResponse<AuthUserDto> me() {
        CurrentUserDto user = currentUserService.currentUser();
        return ApiResponse.ok(AuthUserDto.of(user, menuService.menusFor(user.role())));
    }

    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        CurrentUserDto user = currentUserService.currentUser();
        authService.changePassword(user, request.oldPassword(), request.newPassword(),
                request.confirmPassword(), httpRequest);
        return ApiResponse.ok();
    }
}
