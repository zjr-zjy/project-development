package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-03 学籍状态变更与账户联动自测:
 * 状态机流转(在读→休学/退学/毕业,休学→在读/退学,退学/毕业终态)、
 * 退学/毕业同步禁用账户、休学不禁用、非法流转 2003、非法取值 9000。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentStatusChangeTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private int seq = 0;

    @BeforeEach
    void setUp() throws Exception {
        createdStudentIds.clear();
        createdUsernames.clear();
        createAccount("admin_b03", Role.ADMIN);
        adminSession = login("admin_b03");
    }

    @AfterEach
    void cleanup() {
        createdStudentIds.forEach(id -> studentRepository.findById(id)
                .ifPresent(s -> {
                    accountRepository.findByRoleAndRefId(Role.STUDENT, id)
                            .ifPresent(accountRepository::delete);
                    studentRepository.delete(s);
                }));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_b03").ifPresent(accountRepository::delete);
    }

    @Test
    void suspend_student_keepsAccountEnabled() throws Exception {
        Student student = createStudentWithAccount();
        changeStatus(student.getId(), "休学")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThatStatus(student.getId(), "休学");
        assertThatAccountEnabled(student.getId(), 1);
    }

    @Test
    void dropout_student_disablesAccount() throws Exception {
        Student student = createStudentWithAccount();
        changeStatus(student.getId(), "退学")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThatStatus(student.getId(), "退学");
        // 退学为终态且账户同步禁用
        assertThatAccountEnabled(student.getId(), 0);
        changeStatus(student.getId(), "在读")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2003));
    }

    @Test
    void graduate_student_disablesAccount() throws Exception {
        Student student = createStudentWithAccount();
        changeStatus(student.getId(), "毕业")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThatStatus(student.getId(), "毕业");
        assertThatAccountEnabled(student.getId(), 0);
        changeStatus(student.getId(), "休学")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2003));
    }

    @Test
    void resume_fromSuspended_allowsBackToEnrolled() throws Exception {
        Student student = createStudentWithAccount();
        changeStatus(student.getId(), "休学").andExpect(jsonPath("$.code").value(0));
        assertThatAccountEnabled(student.getId(), 1);
        changeStatus(student.getId(), "在读").andExpect(jsonPath("$.code").value(0));
        assertThatStatus(student.getId(), "在读");
        assertThatAccountEnabled(student.getId(), 1);
    }

    @Test
    void suspended_toGraduate_isRejected() throws Exception {
        Student student = createStudentWithAccount();
        changeStatus(student.getId(), "休学").andExpect(jsonPath("$.code").value(0));
        // 休学只允许 在读/退学,不允许直接毕业
        changeStatus(student.getId(), "毕业")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2003));
        assertThatStatus(student.getId(), "休学");
    }

    @Test
    void illegalStatusValue_returns9000() throws Exception {
        Student student = createStudentWithAccount();
        mockMvc.perform(patch("/api/students/" + student.getId() + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"转学\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    private org.springframework.test.web.servlet.ResultActions changeStatus(Long id, String status)
            throws Exception {
        return mockMvc.perform(patch("/api/students/" + id + "/status")
                .session(adminSession)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"" + status + "\",\"reason\":\"测试变更\"}")
                .with(csrf().asHeader()));
    }

    private void assertThatStatus(Long id, String expected) {
        org.assertj.core.api.Assertions.assertThat(
                        studentRepository.findById(id).orElseThrow().getStatus())
                .isEqualTo(expected);
    }

    private void assertThatAccountEnabled(Long studentId, int expectedStatus) {
        org.assertj.core.api.Assertions.assertThat(
                        accountRepository.findByRoleAndRefId(Role.STUDENT, studentId).orElseThrow().getStatus())
                .isEqualTo(expectedStatus);
    }

    private Student createStudentWithAccount() {
        seq++;
        Student student = new Student();
        student.setStudentNo("20240501" + String.format("%02d", seq));
        student.setName("状态测试" + seq);
        student.setGender("男");
        student.setClassName("网工2401");
        student.setMajor("网络工程");
        student.setGradeYear(2024);
        student.setEnrollDate(LocalDate.of(2024, 9, 1));
        student = studentRepository.save(student);
        createdStudentIds.add(student.getId());
        createAccount(student.getStudentNo(), Role.STUDENT);
        // 关联 refId 与禁用联动需要
        UserAccount account = accountRepository.findByUsername(student.getStudentNo()).orElseThrow();
        account.setRefId(student.getId());
        accountRepository.save(account);
        return student;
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
