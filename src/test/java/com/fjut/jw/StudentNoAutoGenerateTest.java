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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 学号自动生成:不传 studentNo 时按 S+学院号(2位)+专业号(4位)+入学年份(4位)+流水(3位) 生成,
 * 流水按同前缀 001 递增,账户联动创建(用户名=自动学号);学院号与专业号不匹配/缺编号 9000。
 * 造数走真实链路(admin REST 创建),入学日期固定 2026-03-02,按生成前缀双向清理防残留。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentNoAutoGenerateTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    /** 固定入学日期:年份参与前缀,流水按学院+专业+年份分组递增 */
    private static final String ENROLL_DATE = "2026-03-02";
    private static final int ENROLL_YEAR = 2026;

    /** 01 学院首个专业的专业号与名称(major 文本须与主数据名称一致,applyMajorAssociation 校验) */
    private String majorNo;
    private String majorName;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        UserAccount admin = new UserAccount();
        admin.setUsername("admin_sno");
        admin.setPasswordHash(passwordEncoder.encode("12345678a"));
        admin.setRole(Role.ADMIN);
        admin.setStatus(1);
        accountRepository.save(admin);
        adminSession = login("admin_sno", "12345678a");
        // 01 学院首个专业(B-09 主数据,专业号=学院号2位+院内序号2位);中文响应须显式 UTF-8 解码,默认 ISO-8859-1 会乱码
        MvcResult majorResult = mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .get("/api/majors?collegeNo=01&size=1")
                                .session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        String majorBody = majorResult.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        java.util.Map<String, Object> major = com.jayway.jsonpath.JsonPath.read(majorBody, "$.data.items[0]");
        majorNo = (String) major.get("majorNo");
        majorName = (String) major.get("name");
    }

    @AfterEach
    void cleanup() {
        // 双向清理:按自动生成前缀(S+01+专业号+2026)删学生与联动账户,防重跑残留
        String prefix = "S01" + majorNo + ENROLL_YEAR;
        studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().startsWith(prefix))
                .forEach(s -> {
                    accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                            .ifPresent(accountRepository::delete);
                    studentRepository.delete(s);
                });
        accountRepository.findByUsername("admin_sno").ifPresent(accountRepository::delete);
    }

    @Test
    void create_withoutStudentNo_generatesPrefixedNo() throws Exception {
        MvcResult result = createStudent("生成测试甲");
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        Student student = studentRepository.findById(id).orElseThrow();
        String expected = "S01" + majorNo + ENROLL_YEAR + "001";
        assertThat(student.getStudentNo()).isEqualTo(expected);
        assertThat(student.getMajorId()).as("专业关联落库").isNotNull();
        assertThat(accountRepository.findByUsername(expected))
                .as("账户联动创建,用户名=自动学号").isPresent();
    }

    @Test
    void create_sameSeedGroup_serialIncrements() throws Exception {
        createStudent("生成测试乙");
        createStudent("生成测试丙");
        String prefix = "S01" + majorNo + ENROLL_YEAR;
        assertThat(studentRepository.findAll().stream()
                .map(Student::getStudentNo)
                .filter(no -> no.equals(prefix + "001")).count()).isEqualTo(1);
        assertThat(studentRepository.findAll().stream()
                .map(Student::getStudentNo)
                .filter(no -> no.equals(prefix + "002")).count()).isEqualTo(1);
    }

    @Test
    void create_majorMismatchCollege_rejected9000() throws Exception {
        // 专业号前两位(02)与学院号(01)不一致
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试丁\",\"gender\":\"男\",\"className\":\"测试班\","
                                + "\"major\":\"测试专业\",\"gradeYear\":2026,\"enrollDate\":\"" + ENROLL_DATE + "\","
                                + "\"collegeNo\":\"01\",\"majorNo\":\"0201\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    @Test
    void create_missingCollegeOrMajor_rejected9000() throws Exception {
        // 缺学院号
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试戊\",\"gender\":\"男\",\"className\":\"测试班\","
                                + "\"major\":\"" + majorName + "\",\"gradeYear\":2026,\"enrollDate\":\"" + ENROLL_DATE + "\","
                                + "\"majorNo\":\"" + majorNo + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
        // 缺专业号
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试己\",\"gender\":\"男\",\"className\":\"测试班\","
                                + "\"major\":\"" + majorName + "\",\"gradeYear\":2026,\"enrollDate\":\"" + ENROLL_DATE + "\","
                                + "\"collegeNo\":\"01\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    private MvcResult createStudent(String name) throws Exception {
        return mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"className\":\"测试班\","
                                + "\"major\":\"" + majorName + "\",\"gradeYear\":2026,\"enrollDate\":\"" + ENROLL_DATE + "\","
                                + "\"collegeNo\":\"01\",\"majorNo\":\"" + majorNo + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
    }

    private MockHttpSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
