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
 * 学生学号不传由后端自动生成(S+学院号+专业号+入学年份+流水)、教师 T+学院号+专业号+入职年份+流水(自动生成)、管理员 A0000x 式均可创建并登录;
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
    private com.fjut.jw.student.MajorApi majorApi;

    /** 01 学院首个专业(工号自动生成归属,MajorDto.id 为字符串契约) */
    private String csMajorId;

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

    /** 本类创建的教师生成工号,前后按其精确清理 */
    private String createdTeacherNo;

    /** 自动生成学号的学生主键(前后按其精确清理学籍行与关联账户) */
    private Long createdStudentId;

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
        admin.setPasswordHash(passwordEncoder.encode("12345678a"));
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
        for (String studentNo : new String[]{LEGACY_STUDENT_NO}) {
            studentRepository.findAll().stream()
                    .filter(s -> s.getStudentNo().equals(studentNo))
                    .forEach(s -> {
                        accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                                .ifPresent(accountRepository::delete);
                        studentRepository.delete(s);
                    });
        }
        if (createdStudentId != null) {
            accountRepository.findByRoleAndRefId(Role.STUDENT, createdStudentId)
                    .ifPresent(accountRepository::delete);
            studentRepository.findById(createdStudentId).ifPresent(studentRepository::delete);
            createdStudentId = null;
        }
        if (createdTeacherNo != null) {
            teacherRepository.findAll().stream()
                    .filter(t -> t.getTeacherNo().equals(createdTeacherNo))
                    .forEach(t -> {
                        accountRepository.findByRoleAndRefId(Role.TEACHER, t.getId())
                                .ifPresent(accountRepository::delete);
                        teacherRepository.delete(t);
                    });
            createdTeacherNo = null;
        }
        accountRepository.findByUsername(ADMIN_NO).ifPresent(accountRepository::delete);
    }

    @Test
    void adminAccount_a0000xFormat_canLogin() throws Exception {
        // 管理员工号口径:A + 学院位 00 + 流水号(3 位),编号规则全局约定(A-12/B-10)
        mockMvc.perform(post("/api/admin/users").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"username\":\"" + ADMIN_NO + "\",\"password\":\"12345678a\","
                                + "\"role\":\"ADMIN\",\"displayName\":\"教务管理员\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdUsernames.add(ADMIN_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + ADMIN_NO + "\",\"password\":\"12345678a\"}")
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
        // 旧样式学号(短于 12 位)仍可建档并登录:统一口径兼容存量(显式学号契约用例,保留)
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"" + LEGACY_STUDENT_NO + "\",\"name\":\"旧口径甲\",\"gender\":\"男\","
                                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdUsernames.add(LEGACY_STUDENT_NO);
        resetPasswordTo(LEGACY_STUDENT_NO);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + LEGACY_STUDENT_NO + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("STUDENT"));
    }

    @Test
    void autoGeneratedStudentNo_canLogin() throws Exception {
        // 新口径:不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),账户用户名即生成学号
        long studentId = createStudentViaApi("新口径甲", "网工2401", "网络工程", "01", "0103");
        createdStudentId = studentId;
        String generatedNo = studentRepository.findById(studentId).orElseThrow().getStudentNo();
        createdUsernames.add(generatedNo);
        resetPasswordTo(generatedNo);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + generatedNo + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.username").value(generatedNo));
    }

    @Test
    void teacherTFormatNo_canLogin() throws Exception {
        // 教师工号口径:不传工号,后端按 T+学院号(2)+专业号(4)+入职年份(4)+流水(3) 自动生成,共 14 位
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
        if (csMajorId == null) {
            csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        }
                MvcResult result = mockMvc.perform(post("/api/teachers").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"name\":\"统登教师\",\"gender\":\"男\","
                                + "\"title\":\"讲师\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\","
                                + "\"qualification\":\"\",\"phone\":\"\",\"email\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long teacherId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成,回读生成工号用于登录断言与清理
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        createdTeacherNo = teacherNo;
        createdUsernames.add(teacherNo);
        resetPasswordTo(teacherNo);
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + teacherNo + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.role").value("TEACHER"));
    }

    // ---------- 辅助 ----------

    /** 关联账户初始密码为 12345678a(AccountApiImpl 口径);测试统一重置为 12345678a,聚焦登录名口径 */
    private void resetPasswordTo(String username) {
        UserAccount account = accountRepository.findByUsername(username).orElseThrow();
        account.setPasswordHash(passwordEncoder.encode("12345678a"));
        accountRepository.save(account);
    }

    /** 学生造数:不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),返回学生主键 */
    private long createStudentViaApi(String name, String className, String major,
                                     String collegeNo, String majorNo) throws Exception {
        String body = "{\"studentNo\":\"\",\"name\":\"" + name + "\",\"gender\":\"男\","
                + "\"className\":\"" + className + "\",\"major\":\"" + major + "\",\"gradeYear\":2024,"
                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\""
                + (collegeNo != null ? ",\"collegeNo\":\"" + collegeNo + "\",\"majorNo\":\"" + majorNo + "\"" : "")
                + "}";
        MvcResult result = mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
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
