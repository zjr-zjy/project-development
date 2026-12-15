package com.fjut.jw;

import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 申请撤回接口自测(D-13 走查修复):
 * POST /api/applications/{appId}/withdraw 六类申请通用;仅申请人本人、仅待审核可撤;
 * 非本人/不存在 7007,终态 7003,未登录 401;教师/学生各按本人身份撤回。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApplicationWithdrawTest {

    private static final String TEACHER_NO = "T0101032099001";
    private static final String OTHER_TEACHER_NO = "T0101032099002";
    private static final String STUDENT_NO = "S0101032025901";
    private static final String ADMIN_NO = "admin_wd";
    private static final String PASSWORD = "12345678a";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockHttpSession teacherSession;
    private MockHttpSession otherTeacherSession;
    private MockHttpSession studentSession;
    private MockHttpSession adminSession;

    private final List<String> appIds = new ArrayList<>();
    private final List<String> usernames = List.of(TEACHER_NO, OTHER_TEACHER_NO, STUDENT_NO, ADMIN_NO);

    @BeforeEach
    void setUp() throws Exception {
        cleanup();
        appIds.clear();

        insertTeacher(TEACHER_NO, "撤回测试教师");
        insertTeacher(OTHER_TEACHER_NO, "撤回其他教师");
        insertStudent(STUDENT_NO, "撤回测试学生");

        Long teacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM teacher WHERE teacher_no = ?", Long.class, TEACHER_NO);
        Long otherTeacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM teacher WHERE teacher_no = ?", Long.class, OTHER_TEACHER_NO);
        Long studentId = jdbcTemplate.queryForObject(
                "SELECT id FROM student WHERE student_no = ?", Long.class, STUDENT_NO);

        createAccount(TEACHER_NO, Role.TEACHER, teacherId);
        createAccount(OTHER_TEACHER_NO, Role.TEACHER, otherTeacherId);
        createAccount(STUDENT_NO, Role.STUDENT, studentId);
        createAccount(ADMIN_NO, Role.ADMIN, null);

        teacherSession = login(TEACHER_NO);
        otherTeacherSession = login(OTHER_TEACHER_NO);
        studentSession = login(STUDENT_NO);
        adminSession = login(ADMIN_NO);
    }

    @AfterEach
    void tearDown() {
        appIds.forEach(applicationRepository::deleteById);
        cleanup();
    }

    private void cleanup() {
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        jdbcTemplate.update("DELETE FROM teacher WHERE teacher_no IN (?, ?)", TEACHER_NO, OTHER_TEACHER_NO);
        jdbcTemplate.update("DELETE FROM student WHERE student_no = ?", STUDENT_NO);
    }

    private void insertTeacher(String teacherNo, String name) {
        jdbcTemplate.update(
                "INSERT INTO teacher (teacher_no, name, gender, department, status) VALUES (?, ?, ?, ?, ?)",
                teacherNo, name, "男", "计算机学院", "在职");
    }

    private void insertStudent(String studentNo, String name) {
        jdbcTemplate.update(
                "INSERT INTO student (student_no, name, gender, class_name, major, grade_year, status, enroll_date)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                studentNo, name, "男", "计算机2401", "计算机科学与技术", 2025, "在读", "2025-09-01");
    }

    private void createAccount(String username, Role role, Long refId) {
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(PASSWORD));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private String saveApp(String type, String applicantId, String status) {
        String appId = String.format("SQ%s991231%03d", type, appIds.size() + 1);
        Application application = new Application();
        application.setAppId(appId);
        application.setType(type);
        application.setApplicantId(applicantId);
        application.setPayload("{}");
        application.setStatus(status);
        applicationRepository.save(application);
        appIds.add(appId);
        return appId;
    }

    private void withdraw(String appId, MockHttpSession session, int expectedCode) throws Exception {
        mockMvc.perform(post("/api/applications/" + appId + "/withdraw")
                        .session(session)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(expectedCode));
    }

    @Test
    void teacherWithdrawsEveryApplicationType() throws Exception {
        for (String type : List.of("X", "T", "Y", "C", "R", "M")) {
            String appId = saveApp(type, TEACHER_NO, "PENDING");

            mockMvc.perform(post("/api/applications/" + appId + "/withdraw")
                            .session(teacherSession)
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.appId").value(appId))
                    .andExpect(jsonPath("$.data.type").value(type))
                    .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));

            assertThat(applicationRepository.findById(appId).orElseThrow().getStatus())
                    .isEqualTo("WITHDRAWN");
        }
    }

    @Test
    void studentWithdrawsOwnYcmApplications() throws Exception {
        for (String type : List.of("Y", "C", "M")) {
            String appId = saveApp(type, STUDENT_NO, "PENDING");

            mockMvc.perform(post("/api/applications/" + appId + "/withdraw")
                            .session(studentSession)
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.status").value("WITHDRAWN"));

            assertThat(applicationRepository.findById(appId).orElseThrow().getStatus())
                    .isEqualTo("WITHDRAWN");
        }
    }

    @Test
    void nonApplicantCannotWithdraw() throws Exception {
        String appId = saveApp("M", TEACHER_NO, "PENDING");

        withdraw(appId, otherTeacherSession, 7007);
        withdraw(appId, studentSession, 7007);
        withdraw(appId, adminSession, 7007);

        assertThat(applicationRepository.findById(appId).orElseThrow().getStatus())
                .isEqualTo("PENDING");
    }

    @Test
    void nonPendingApplicationCannotBeWithdrawn() throws Exception {
        for (String status : List.of("APPROVED", "REJECTED", "WITHDRAWN")) {
            String appId = saveApp("M", TEACHER_NO, status);
            withdraw(appId, teacherSession, 7003);
            assertThat(applicationRepository.findById(appId).orElseThrow().getStatus())
                    .isEqualTo(status);
        }
    }

    @Test
    void unknownApplicationReturns7007() throws Exception {
        withdraw("SQX991231999", teacherSession, 7007);
    }

    @Test
    void withdrawWithoutLoginReturns401() throws Exception {
        String appId = saveApp("M", TEACHER_NO, "PENDING");
        mockMvc.perform(post("/api/applications/" + appId + "/withdraw")
                        .with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }
}
