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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A-05 角色访问矩阵:
 * - 未认证访问受保护接口 -> 401
 * - 学生/教师访问 /api/admin/** -> 403
 * - 管理员通过 URL 权限校验(A-06 实现账户接口前,该路径暂无处理器 -> 404,证明已放行)
 * - 三角色 /api/auth/me 与菜单按角色返回
 */
@SpringBootTest
@AutoConfigureMockMvc
class RoleAccessMatrixTest {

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

    private void createAccount(String username, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("12345678a"));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        createdUsernames.add(username);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void anonymous_adminPath_returns401() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void student_adminPath_returns403() throws Exception {
        createAccount("stu_a05_1", Role.STUDENT);
        MockHttpSession session = login("stu_a05_1");
        mockMvc.perform(get("/api/admin/users").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void teacher_adminPath_returns403() throws Exception {
        createAccount("tea_a05_1", Role.TEACHER);
        MockHttpSession session = login("tea_a05_1");
        mockMvc.perform(get("/api/admin/users").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void admin_adminPath_returns200() throws Exception {
        createAccount("adm_a05_1", Role.ADMIN);
        MockHttpSession session = login("adm_a05_1");
        // A-06 已实现账户接口:管理员通过 URL 权限后应正常访问
        mockMvc.perform(get("/api/admin/users").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items").isArray());
    }

    @Test
    void menus_matchRole() throws Exception {
        createAccount("stu_a05_2", Role.STUDENT);
        createAccount("tea_a05_2", Role.TEACHER);
        createAccount("adm_a05_2", Role.ADMIN);

        mockMvc.perform(get("/api/auth/me").session(login("stu_a05_2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("STUDENT"))
                // 2026-12-12 拍板扩展:学生菜单新增申请中心(Y/C/M)
                .andExpect(jsonPath("$.data.menus.length()").value(4))
                .andExpect(jsonPath("$.data.menus[0]").value("my-courses"))
                .andExpect(jsonPath("$.data.menus[1]").value("my-grades"))
                .andExpect(jsonPath("$.data.menus[2]").value("my-timetable"))
                .andExpect(jsonPath("$.data.menus[3]").value("application-center"));

        mockMvc.perform(get("/api/auth/me").session(login("tea_a05_2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("TEACHER"))
                .andExpect(jsonPath("$.data.menus.length()").value(4))
                .andExpect(jsonPath("$.data.menus[0]").value("my-courses"))
                .andExpect(jsonPath("$.data.menus[1]").value("grade-input"))
                .andExpect(jsonPath("$.data.menus[2]").value("application-center"))
                .andExpect(jsonPath("$.data.menus[3]").value("my-timetable"));

        mockMvc.perform(get("/api/auth/me").session(login("adm_a05_2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.menus.length()").value(12))
                .andExpect(jsonPath("$.data.menus[0]").value("admin-users"))
                .andExpect(jsonPath("$.data.menus[5]").value("admin-grades"))
                .andExpect(jsonPath("$.data.menus[6]").value("admin-grade-statistics"))
                .andExpect(jsonPath("$.data.menus[7]").value("venue-admin"))
                .andExpect(jsonPath("$.data.menus[8]").value("schedule-admin"))
                .andExpect(jsonPath("$.data.menus[9]").value("admin-application-review"))
                .andExpect(jsonPath("$.data.menus[10]").value("master-data"))
                .andExpect(jsonPath("$.data.menus[11]").value("admin-audit-logs"));
    }

    @Test
    void allRoles_canAccessAuthenticatedEndpoint() throws Exception {
        createAccount("stu_a05_3", Role.STUDENT);
        createAccount("tea_a05_3", Role.TEACHER);
        createAccount("adm_a05_3", Role.ADMIN);

        for (String username : List.of("stu_a05_3", "tea_a05_3", "adm_a05_3")) {
            mockMvc.perform(get("/api/auth/me").session(login(username)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0));
        }
    }

    // ===== A-14 二期权限矩阵 =====
    // 语义约定:新路径 URL 层仅做"登录放行/管理限定",业务角色校验在业务层
    // (D-10 申请人仅教师 7004、D-11 审核、C-12/C-13 课表与日历);业务实现交付前
    // 放行路径返回 404(沿用一期"404 证明已放行"口径)。

    @Test
    void anonymous_applicationPaths_return401() throws Exception {
        mockMvc.perform(post("/api/applications").with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
        mockMvc.perform(post("/api/applications/1/review").with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void anonymous_scheduleAndRosterPaths_return401() throws Exception {
        mockMvc.perform(get("/api/schedules/student"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
        mockMvc.perform(get("/api/teaching-classes/1/roster"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void applicationSubmit_urlLayerPassesTeacherStudentAdmin() throws Exception {
        createAccount("tea_a14_1", Role.TEACHER);
        createAccount("stu_a14_1", Role.STUDENT);
        createAccount("adm_a14_1", Role.ADMIN);
        // 提交申请对登录角色全部放行(URL 层不拦);D-10 交付后业务层校验:
        // 教师(角色通过,但 type=Z 非法)-> 7001;学生发起 X -> 7004;管理员 -> 7004
        // (2026-12-12 拍板扩展:教师全部六类,学生仅 Y/C/M,管理员无申请)
        for (String username : List.of("tea_a14_1", "stu_a14_1", "adm_a14_1")) {
            mockMvc.perform(post("/api/applications")
                            .session(login(username))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"type\":\"Z\",\"payload\":{}}")
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/applications")
                        .session(login("tea_a14_1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"Z\",\"payload\":{}}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(7001));
        mockMvc.perform(post("/api/applications")
                        .session(login("stu_a14_1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"X\",\"payload\":{}}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(7004));
        mockMvc.perform(post("/api/applications")
                        .session(login("adm_a14_1"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"X\",\"payload\":{}}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(7004));
    }

    @Test
    void applicationReview_adminOnlyAtUrlLayer() throws Exception {
        createAccount("tea_a14_2", Role.TEACHER);
        createAccount("stu_a14_2", Role.STUDENT);
        createAccount("adm_a14_2", Role.ADMIN);
        // 学生/教师审核 -> URL 层 403(APP_REVIEW 仅管理员)
        mockMvc.perform(post("/api/applications/1/review")
                        .session(login("stu_a14_2"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
        mockMvc.perform(post("/api/applications/1/review")
                        .session(login("tea_a14_2"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
        // 管理员放行至业务层;D-11 交付后 review 编排可达,申请不存在返回 7007
        mockMvc.perform(post("/api/applications/1/review")
                        .session(login("adm_a14_2"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"APPROVE\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(7007));
    }
}
