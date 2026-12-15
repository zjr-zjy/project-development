package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.CollegeDto;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 工号自动生成(V7010):不传 teacherNo 时按 T+学院号(2位)+专业号(4位)+入职年份(4位)+流水(3位) 生成,
 * 流水按同前缀 001 递增,账户联动创建(用户名=自动工号);专业归属学院不一致/缺专业/缺入职时间 9000。
 * 造数走真实链路(admin REST 创建),入职时间固定 2026-03-02,按生成前缀双向清理防残留。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TeacherNoAutoGenerateTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private MajorApi majorApi;

    /** 固定入职日期:年份参与前缀,流水按学院+专业+年份分组递增 */
    private static final String HIRE_DATE = "2026-03-02";
    private static final int HIRE_YEAR = 2026;

    private String college01Id;
    private MajorDto major01;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        // 防御性清理共享库可能残留的 admin_tno,再建档
        accountRepository.findByUsername("admin_tno").ifPresent(accountRepository::delete);
        UserAccount admin = new UserAccount();
        admin.setUsername("admin_tno");
        admin.setPasswordHash(passwordEncoder.encode("12345678a"));
        admin.setRole(Role.ADMIN);
        admin.setStatus(1);
        accountRepository.save(admin);
        adminSession = login("admin_tno", "12345678a");
        college01Id = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo()))
                .findFirst().orElseThrow().id();
        major01 = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow();
    }

    @AfterEach
    void cleanup() {
        // 双向清理:按自动生成前缀(T+01+专业号+2026)删教师与联动账户,防重跑残留
        String prefix = "T01" + major01.majorNo() + HIRE_YEAR;
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(prefix))
                .forEach(teacherRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(prefix))
                .forEach(accountRepository::delete);
        accountRepository.findByUsername("admin_tno").ifPresent(accountRepository::delete);
    }

    @Test
    void create_withoutTeacherNo_generatesPrefixedNo() throws Exception {
        MvcResult result = createTeacher("生成测试甲");
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        Teacher teacher = teacherRepository.findById(id).orElseThrow();
        String expected = "T01" + major01.majorNo() + HIRE_YEAR + "001";
        assertThat(teacher.getTeacherNo()).isEqualTo(expected);
        assertThat(teacher.getMajorId()).isEqualTo(Long.valueOf(major01.id()));
        assertThat(teacher.getHireDate().toString()).isEqualTo(HIRE_DATE);
        assertThat(accountRepository.findByUsername(expected))
                .as("账户联动创建,用户名=自动工号").isPresent();
    }

    @Test
    void create_sameSeedGroup_serialIncrements() throws Exception {
        createTeacher("生成测试乙");
        createTeacher("生成测试丙");
        String prefix = "T01" + major01.majorNo() + HIRE_YEAR;
        assertThat(teacherRepository.findAll().stream()
                .map(Teacher::getTeacherNo)
                .filter(no -> no.equals(prefix + "001")).count()).isEqualTo(1);
        assertThat(teacherRepository.findAll().stream()
                .map(Teacher::getTeacherNo)
                .filter(no -> no.equals(prefix + "002")).count()).isEqualTo(1);
    }

    @Test
    void create_majorBelongsToOtherCollege_rejected9000() throws Exception {
        MajorDto major02 = majorApi.listByCollegeNo("02").stream().findFirst().orElseThrow();
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试丁\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":" + major02.id() + ",\"hireDate\":\"" + HIRE_DATE + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    @Test
    void create_missingMajorOrHireDate_rejected9000() throws Exception {
        // 缺专业
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试戊\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"hireDate\":\"" + HIRE_DATE + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
        // 缺入职时间
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"生成测试己\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":" + major01.id() + "}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    private MvcResult createTeacher(String name) throws Exception {
        return mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":" + major01.id() + ",\"hireDate\":\"" + HIRE_DATE + "\"}")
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
