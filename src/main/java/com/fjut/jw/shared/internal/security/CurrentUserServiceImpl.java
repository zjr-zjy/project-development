package com.fjut.jw.shared.internal.security;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 当前用户上下文实现:登录成功后 principal 为 CurrentUserDto。
 */
@Service
public class CurrentUserServiceImpl implements CurrentUserService {

    @Override
    public CurrentUserDto currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof CurrentUserDto dto) {
            return dto;
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED);
    }

    @Override
    public CurrentUserDto requireRole(Role... roles) {
        CurrentUserDto dto = currentUser();
        for (Role role : roles) {
            if (dto.role() == role) {
                return dto;
            }
        }
        throw new BusinessException(ErrorCode.FORBIDDEN);
    }
}
