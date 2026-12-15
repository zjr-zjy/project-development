package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A-04 认证流程自测:正确/错误密码、锁定、禁用、会话、改密。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdUsernames = new ArrayList<>();

    @BeforeEach
    void setUp() {
        createdUsernames.clear();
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

    private MockHttpSession loginAndGetSession(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        // 登录成功会重建 Session(防会话固定),取新会话用于后续请求
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void loginSuccess_returnsUserAndMenus() throws Exception {
        createAccount("stu_a04_1", "12345678a", Role.STUDENT, 1);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_1\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value("stu_a04_1"))
                .andExpect(jsonPath("$.data.role").value("STUDENT"))
                .andExpect(jsonPath("$.data.menus").isArray())
                .andExpect(jsonPath("$.data.menus[0]").value("my-courses"))
                .andExpect(jsonPath("$.data.userId").isString());
    }

    @Test
    void loginWrongPassword_returns1001() throws Exception {
        createAccount("stu_a04_2", "12345678a", Role.STUDENT, 1);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_2\",\"password\":\"WrongPass1\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1001));
    }

    @Test
    void loginLockedAfter5Failures_returns1003() throws Exception {
        createAccount("stu_a04_3", "12345678a", Role.STUDENT, 1);
        for (int i = 1; i <= 4; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"stu_a04_3\",\"password\":\"WrongPass1\"}")
                            .with(csrf().asHeader()))
                    .andExpect(jsonPath("$.code").value(1001));
        }
        // 第 5 次失败触发锁定
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_3\",\"password\":\"WrongPass1\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1003));
        // 锁定期间即使密码正确也拒绝,且不校验密码
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_3\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1003));
    }

    @Test
    void loginDisabledAccount_returns1002() throws Exception {
        createAccount("stu_a04_4", "12345678a", Role.STUDENT, 0);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_4\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1002));
    }

    @Test
    void meWithoutLogin_returns401() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void meAfterLogin_returnsCurrentUser() throws Exception {
        createAccount("stu_a04_5", "12345678a", Role.STUDENT, 1);
        MockHttpSession session = loginAndGetSession("stu_a04_5", "12345678a");
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value("stu_a04_5"));
    }

    @Test
    void changePassword_fullFlow() throws Exception {
        createAccount("stu_a04_6", "12345678a", Role.STUDENT, 1);
        MockHttpSession session = loginAndGetSession("stu_a04_6", "12345678a");

        // 原密码错误
        mockMvc.perform(put("/api/auth/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"WrongOld1\",\"newPassword\":\"New12345678a\",\"confirmPassword\":\"New12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1006));
        // 新密码太弱
        mockMvc.perform(put("/api/auth/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"12345678a\",\"newPassword\":\"abcdefgh\",\"confirmPassword\":\"abcdefgh\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1007));
        // 两次输入不一致
        mockMvc.perform(put("/api/auth/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"12345678a\",\"newPassword\":\"New12345678a\",\"confirmPassword\":\"New12345678aX\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        // 修改成功
        mockMvc.perform(put("/api/auth/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"12345678a\",\"newPassword\":\"New12345678a\",\"confirmPassword\":\"New12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
        // 新密码可登录
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"stu_a04_6\",\"password\":\"New12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void disabledAccount_invalidatesExistingSession() throws Exception {
        createAccount("stu_a04_7", "12345678a", Role.STUDENT, 1);
        MockHttpSession session = loginAndGetSession("stu_a04_7", "12345678a");
        // 登录后禁用账户
        accountRepository.findByUsername("stu_a04_7").ifPresent(account -> {
            account.setStatus(0);
            accountRepository.save(account);
        });
        // 下一次请求即失效
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void logout_clearsSession() throws Exception {
        createAccount("stu_a04_8", "12345678a", Role.STUDENT, 1);
        MockHttpSession session = loginAndGetSession("stu_a04_8", "12345678a");
        mockMvc.perform(post("/api/auth/logout").session(session).with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }
}
