package com.fjut.jw;

import com.fjut.jw.shared.internal.model.AuditLog;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.AuditLogRepository;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A-07 审计切面:账户创建/启停/重置/失败动作自动落审计,含操作人与对象。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditAspectTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdUsernames = new ArrayList<>();

    @BeforeEach
    void setUp() {
        createdUsernames.clear();
        createAccount("adm_a07_owner", "12345678a", Role.ADMIN, 1);
    }

    @AfterEach
    void cleanup() {
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    private void createAccount(String username, String password, Role role, Integer status) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(status);
        accountRepository.save(account);
        createdUsernames.add(username);
    }

    private MockHttpSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void accountActions_areAuditedWithOperatorAndObject() throws Exception {
        MockHttpSession admin = login("adm_a07_owner", "12345678a");
        Long adminId = accountRepository.findByUsername("adm_a07_owner").orElseThrow().getId();

        // 创建账户 -> ACCOUNT_CREATE
        mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a07_new\",\"password\":\"New12345678a\",\"role\":\"ADMIN\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());
        createdUsernames.add("adm_a07_new");
        Long newId = accountRepository.findByUsername("adm_a07_new").orElseThrow().getId();

        // 启用/禁用 -> ACCOUNT_STATUS_CHANGE(对象为被操作账户)
        mockMvc.perform(patch("/api/admin/users/" + newId + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":0,\"reason\":\"测试\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());

        // 重置密码 -> PASSWORD_RESET
        mockMvc.perform(post("/api/admin/users/" + newId + "/reset-password").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"Reset12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());

        List<AuditLog> createLogs = auditLogRepository.findByActionOrderByIdDesc("ACCOUNT_CREATE");
        assertThat(createLogs).isNotEmpty();
        AuditLog latestCreate = createLogs.get(0);
        assertThat(latestCreate.getResult()).isEqualTo("SUCCESS");
        assertThat(latestCreate.getOperatorId()).isEqualTo(adminId);
        assertThat(latestCreate.getObjectType()).isEqualTo("USER_ACCOUNT");

        List<AuditLog> statusLogs = auditLogRepository.findByActionOrderByIdDesc("ACCOUNT_STATUS_CHANGE");
        assertThat(statusLogs).isNotEmpty();
        assertThat(statusLogs.get(0).getObjectId()).isEqualTo(newId);
        assertThat(statusLogs.get(0).getOperatorId()).isEqualTo(adminId);
        assertThat(statusLogs.get(0).getIp()).isNotBlank();

        List<AuditLog> resetLogs = auditLogRepository.findByActionOrderByIdDesc("PASSWORD_RESET");
        assertThat(resetLogs).isNotEmpty();
        assertThat(resetLogs.get(0).getObjectId()).isEqualTo(newId);
    }

    @Test
    void failedAccountAction_isAuditedAsFail() throws Exception {
        MockHttpSession admin = login("adm_a07_owner", "12345678a");
        // 角色不是 ADMIN,业务失败 -> 切面记 FAIL
        mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"tea_a07_fail\",\"password\":\"New12345678a\",\"role\":\"TEACHER\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());

        List<AuditLog> logs = auditLogRepository.findByActionOrderByIdDesc("ACCOUNT_CREATE");
        assertThat(logs).isNotEmpty();
        assertThat(logs.get(0).getResult()).isEqualTo("FAIL");
        assertThat(logs.get(0).getOperatorId()).isNotNull();
    }
}
