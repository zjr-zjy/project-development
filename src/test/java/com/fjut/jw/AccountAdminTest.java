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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A-06 账户管理:创建管理员、分页筛选、启停、重置密码、权限。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountAdminTest {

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
        createAccount("adm_a06_owner", "12345678a", Role.ADMIN, 1);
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

    private String createViaApi(MockHttpSession admin, String username, String password, String role)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password
                                + "\",\"displayName\":\"测试账户\",\"role\":\"" + role + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andReturn();
        createdUsernames.add(username);
        String body = result.getResponse().getContentAsString();
        int start = body.indexOf("\"id\":\"") + 6;
        int end = body.indexOf('"', start);
        return body.substring(start, end);
    }

    @Test
    void createAdmin_success() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        String id = createViaApi(admin, "adm_a06_new", "New12345678a", "ADMIN");
        mockMvc.perform(get("/api/admin/users").session(admin)
                        .param("keyword", "adm_a06_new"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.items[0].role").value("ADMIN"))
                .andExpect(jsonPath("$.data.items[0].displayName").value("测试账户"));
    }

    @Test
    void createAdmin_duplicateUsername_returns1008() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        createViaApi(admin, "adm_a06_dup", "New12345678a", "ADMIN");
        mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_dup\",\"password\":\"New12345678a\",\"role\":\"ADMIN\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1008));
    }

    @Test
    void createAdmin_weakPassword_returns1007() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_weak\",\"password\":\"abcdefgh\",\"role\":\"ADMIN\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1007));
    }

    @Test
    void createNonAdminRole_returns9000() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        mockMvc.perform(post("/api/admin/users").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"tea_a06_api\",\"password\":\"New12345678a\",\"role\":\"TEACHER\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    @Test
    void list_filtersRoleKeywordStatus_page() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        createViaApi(admin, "adm_a06_list1", "New12345678a", "ADMIN");
        createViaApi(admin, "adm_a06_list2", "New12345678a", "ADMIN");

        mockMvc.perform(get("/api/admin/users").session(admin)
                        .param("role", "ADMIN")
                        .param("keyword", "adm_a06_list")
                        .param("status", "1")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.items.length()").value(2));
    }

    @Test
    void disableThenEnable_affectsLogin() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        createViaApi(admin, "adm_a06_toggle", "New12345678a", "ADMIN");
        Long id = accountRepository.findByUsername("adm_a06_toggle").orElseThrow().getId();

        mockMvc.perform(patch("/api/admin/users/" + id + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":0,\"reason\":\"离职\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_toggle\",\"password\":\"New12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1002));

        mockMvc.perform(patch("/api/admin/users/" + id + "/status").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":1}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_toggle\",\"password\":\"New12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void resetPassword_oldFailsNewWorks() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        createViaApi(admin, "adm_a06_reset", "Old12345678a", "ADMIN");
        Long id = accountRepository.findByUsername("adm_a06_reset").orElseThrow().getId();

        mockMvc.perform(post("/api/admin/users/" + id + "/reset-password").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"Reset12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_reset\",\"password\":\"Old12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1001));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"adm_a06_reset\",\"password\":\"Reset12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void student_cannotAccessAccountAdmin() throws Exception {
        createAccount("stu_a06_1", "12345678a", Role.STUDENT, 1);
        MockHttpSession student = login("stu_a06_1", "12345678a");
        mockMvc.perform(get("/api/admin/users").session(student))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void resetPassword_weak_returns1007() throws Exception {
        MockHttpSession admin = login("adm_a06_owner", "12345678a");
        createViaApi(admin, "adm_a06_reset2", "Old12345678a", "ADMIN");
        Long id = accountRepository.findByUsername("adm_a06_reset2").orElseThrow().getId();
        mockMvc.perform(post("/api/admin/users/" + id + "/reset-password").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPassword\":\"short\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(1007));
    }
}
