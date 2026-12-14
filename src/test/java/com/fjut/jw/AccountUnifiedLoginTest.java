package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.repository.StudentRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-10 账户统一登录口径自测(开发规范 A-14):user_account.username 即学号/工号——
 * 学生 12 位学号、教师 T+学院号+流水、管理员 A0000x 式均可创建并登录;
 * 一期 admin 种子账户与旧样式学号账户保留可用,新旧口径兼容。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountUnifiedLoginTest {

@Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    /** 01 计算机学院(B-12 教师造数归属,CollegeDto.id 为字符串契约) */
    private String csCollegeId;

        @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /** 本测试固定使用的登录名,前后清理;取 A00901 避开 dev 种子管理员 A00001~A00005(B-11),防止清理误删种子账号 */
    private static final String ADMIN_NO = "A00901";
    private static final String LEGACY_STUDENT_NO = "2024999901";
    private static final String TWELVE_DIGIT_NO = "202401039901";
    private static final String TEACHER_NO = "T01999";

    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        cleanFixed();
        createdUsernames.clear();
        // 管理账户操作需要管理员会话
        accountRepository.findByUsername("admin_b10u").ifPresent(accountRepository::delete);
        UserAccount admin = new UserAccount();
        admin.setUsername("admin_b10u");
        admin.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        admin.setRole(Role.ADMIN);
        admin.setRefId(1L);
        admin.setStatus(1);
        accountRepository.save(admin);
        createdUsernames.add("admin_b10u");
        adminSession = login("admin_b10u");
    }

    @AfterEach
    void cleanup() {
        cleanFixed();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    private void cleanFixed() {
        for (String studentNo : new String[]{LEGACY_STUDENT_NO, TWELVE_DIGIT_NO}) {
            studentRepository.findAll().stream()
                    .filter(s -> s.getStudentNo().equals(studentNo))
                    .forEach(s -> {
                        accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                                .ifPresent(accountRepository::delete);
                        studentRepository.delete(s);
                    });
        }
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(TEACHER_NO))
                .forEach(t -> {
                    accountRepository.findByRoleAndRefId(Role.TEACHER, t.getId())
                            .ifPresent(accountRepository::delete);
                    teacherRepository.delete(t);
                });
        accountRepository.findByUsername(ADMIN_NO).ifPresent(accountRepository::delete);
    }

    @Test
    void adminAccount_a0000xFormat_canLogin() throws Exception {
        // 管理员工号口径:A + 学院位 00 + 流水号(3 位),编号规则全局约定(A-12/B-10)
        mockMvc.perform(post("/api/admin/users").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"username\":\"" + ADMIN_NO + "\",\"password\":\"Passw0rd\","
                                + "\"role\":\"ADMIN\",\"displayName\":\"教务管理员\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdUsernames.add(ADMIN_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + ADMIN_NO + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("ADMIN"));
    }

    @Test
    void legacyAdminSeed_accountPreservedForCompatibility() {
        // 一期 V1003 初始管理员保留,旧口径不受影响
        UserAccount legacy = accountRepository.findByUsername("admin").orElseThrow();
        assertThat(legacy.getRole()).isEqualTo(Role.ADMIN);
        assertThat(legacy.getStatus()).isEqualTo(1);
    }

    @Test
    void legacyStyleStudentNo_canLogin() throws Exception {
        // 旧样式学号(短于 12 位)仍可建档并登录:统一口径兼容存量
        createStudentViaApi(LEGACY_STUDENT_NO, "旧口径甲", "网工2401", "网络工程", null, null);
        createdUsernames.add(LEGACY_STUDENT_NO);
        resetPasswordTo(LEGACY_STUDENT_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + LEGACY_STUDENT_NO + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("STUDENT"));
    }

    @Test
    void twelveDigitStudentNo_canLogin() throws Exception {
        // 新口径:12 位学号 = 入学年份(4)+专业号(4)+班次(1)+班内序号(3)
        createStudentViaApi(TWELVE_DIGIT_NO, "新口径甲", "网工2401", "网络工程", "01", "0103");
        createdUsernames.add(TWELVE_DIGIT_NO);
        resetPasswordTo(TWELVE_DIGIT_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + TWELVE_DIGIT_NO + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value(TWELVE_DIGIT_NO));
    }

    @Test
    void teacherTFormatNo_canLogin() throws Exception {
        // 教师工号口径:T + 学院号(2) + 流水(3),共 6 位,如 T01001
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
                mockMvc.perform(post("/api/teachers").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"teacherNo\":\"" + TEACHER_NO + "\",\"name\":\"统登教师\",\"gender\":\"男\","
                                + "\"title\":\"讲师\",\"collegeId\":\"" + csCollegeId + "\",\"qualification\":\"\","
                                + "\"phone\":\"\",\"email\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdUsernames.add(TEACHER_NO);
        resetPasswordTo(TEACHER_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + TEACHER_NO + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("TEACHER"));
    }

    // ---------- 辅助 ----------

    /** 关联账户初始密码为编号后 6 位(AccountApiImpl 口径);测试统一重置为 Passw0rd,聚焦登录名口径 */
    private void resetPasswordTo(String username) {
        UserAccount account = accountRepository.findByUsername(username).orElseThrow();
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        accountRepository.save(account);
    }

    private void createStudentViaApi(String studentNo, String name, String className,
                                     String major, String collegeNo, String majorNo) throws Exception {
        String body = "{\"studentNo\":\"" + studentNo + "\",\"name\":\"" + name + "\",\"gender\":\"男\","
                + "\"className\":\"" + className + "\",\"major\":\"" + major + "\",\"gradeYear\":2024,"
                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\""
                + (collegeNo != null ? ",\"collegeNo\":\"" + collegeNo + "\",\"majorNo\":\"" + majorNo + "\"" : "")
                + "}";
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
