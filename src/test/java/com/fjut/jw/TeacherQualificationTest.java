package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-06 任教资格与停用自测:停用/恢复、重复停用 3003、资格维护、
 * 在职候选列表(停用者不出现)、登录用户可访问 options、TeacherApi.isActive/listActiveOptions。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TeacherQualificationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private TeacherApi teacherApi;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdTeacherIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;

    @BeforeEach
    void setUp() throws Exception {
        createdTeacherIds.clear();
        createdUsernames.clear();
        createAccount("admin_b06", Role.ADMIN);
        createAccount("tea_b06", Role.TEACHER);
        adminSession = login("admin_b06");
        teacherSession = login("tea_b06");
    }

    @AfterEach
    void cleanup() {
        createdTeacherIds.forEach(id -> teacherRepository.findById(id)
                .ifPresent(t -> {
                    accountRepository.findByRoleAndRefId(Role.TEACHER, id)
                            .ifPresent(accountRepository::delete);
                    teacherRepository.delete(t);
                }));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    @Test
    void suspend_then_notInOptions_andApiInactive() throws Exception {
        Teacher teacher = createTeacher("网络工程系", "候选甲");
        Teacher other = createTeacher("软件工程系", "候选乙");

        // options: 在职候选按院系排序,含两名教师
        mockMvc.perform(get("/api/teachers/options").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 停用候选甲
        mockMvc.perform(patch("/api/teachers/" + teacher.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"停用\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        assertThat(teacherRepository.findById(teacher.getId()).orElseThrow().getStatus()).isEqualTo("停用");
        // 验收要点:停用教师不出现在候选列表
        List<Long> optionIds = teacherApi.listActiveOptions().stream()
                .map(com.fjut.jw.teacher.TeacherOptionDto::id).toList();
        assertThat(optionIds).doesNotContain(teacher.getId());
        assertThat(optionIds).contains(other.getId());
        assertThat(teacherApi.isActive(teacher.getId())).isFalse();
        assertThat(teacherApi.isActive(other.getId())).isTrue();
    }

    @Test
    void resume_then_backToOptions() throws Exception {
        Teacher teacher = createTeacher("网络工程系", "候选丙");
        suspend(teacher.getId());
        mockMvc.perform(patch("/api/teachers/" + teacher.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"在职\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(teacherRepository.findById(teacher.getId()).orElseThrow().getStatus()).isEqualTo("在职");
        assertThat(teacherApi.isActive(teacher.getId())).isTrue();
    }

    @Test
    void suspend_again_returns3003() throws Exception {
        Teacher teacher = createTeacher("网络工程系", "候选丁");
        suspend(teacher.getId());
        mockMvc.perform(patch("/api/teachers/" + teacher.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"停用\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(3003));
    }

    @Test
    void updateQualification_persists() throws Exception {
        Teacher teacher = createTeacher("网络工程系", "候选戊");
        mockMvc.perform(put("/api/teachers/" + teacher.getId() + "/qualification")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"qualification\":\"计算机网络与信息安全方向\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(teacherRepository.findById(teacher.getId()).orElseThrow().getQualification())
                .isEqualTo("计算机网络与信息安全方向");
    }

    @Test
    void options_departmentFilterAndSorting() throws Exception {
        createTeacher("软件工程系", "排序甲");
        createTeacher("网络工程系", "排序乙");
        createTeacher("网络工程系", "排序丙");
        mockMvc.perform(get("/api/teachers/options")
                        .session(adminSession)
                        .param("department", "网络工程系"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.teacherNo)].name").exists())
                .andReturn();
        // 排序与筛选细节在 TeacherApiImpl 断言:同院系内按姓名升序
        List<String> names = teacherApi.listActiveOptions().stream()
                .map(com.fjut.jw.teacher.TeacherOptionDto::name)
                .filter(n -> n.startsWith("排序"))
                .toList();
        assertThat(names).containsExactly("排序丙", "排序乙", "排序甲");
    }

    @Test
    void options_accessibleByTeacherRole() throws Exception {
        // 契约:GET /api/teachers/options 登录用户可访问(非管理员)
        mockMvc.perform(get("/api/teachers/options").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private void suspend(Long id) throws Exception {
        mockMvc.perform(patch("/api/teachers/" + id + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"停用\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private Teacher createTeacher(String department, String name) {
        Teacher teacher = new Teacher();
        teacher.setTeacherNo("TB06" + String.format("%03d", createdTeacherIds.size() + 1));
        teacher.setName(name);
        teacher.setGender("男");
        teacher.setDepartment(department);
        teacher = teacherRepository.save(teacher);
        createdTeacherIds.add(teacher.getId());
        return teacher;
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
}
