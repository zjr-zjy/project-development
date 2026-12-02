package com.fjut.jw.shared.internal.repository;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.security.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByUsername(String username);

    boolean existsByUsername(String username);

    Optional<UserAccount> findByRoleAndRefId(Role role, Long refId);
}
