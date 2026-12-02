package com.fjut.jw.shared.internal.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.CurrentUserDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 账户禁用即时生效:账户被禁用后,已登录会话在下一次请求时失效。
 */
@Component
public class AccountStatusFilter extends OncePerRequestFilter {

    private final UserAccountRepository accountRepository;
    private final ObjectMapper objectMapper;

    public AccountStatusFilter(UserAccountRepository accountRepository, ObjectMapper objectMapper) {
        this.accountRepository = accountRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CurrentUserDto user
                && user.userId() != null) {
            boolean alive = accountRepository.findById(user.userId())
                    .map(account -> account.getStatus() == 1)
                    .orElse(false);
            if (!alive) {
                SecurityContextHolder.clearContext();
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                objectMapper.writeValue(response.getWriter(), ApiResponse.fail(ErrorCode.UNAUTHORIZED));
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
