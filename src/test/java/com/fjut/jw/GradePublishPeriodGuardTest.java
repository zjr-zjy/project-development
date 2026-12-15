package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-05 录入期 fail-closed 守护(显式清空录入期配置,自持前提):
 * 学期未配置录入期时发布被拒绝(6008),提示缺少配置,不得默认放行。
 * LE-09 起 application-dev.yml 为 2026-2027-1 预置了演示录入期,
 * 故本类显式覆盖该学期为空值,不依赖外部 yml 缺省。
 */
@SpringBootTest(properties = {
        "jw.grade.entry-periods.[2026-2027-1].start=",
        "jw.grade.entry-periods.[2026-2027-1].end="
})
@AutoConfigureMockMvc
class GradePublishPeriodGuardTest {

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
    private CourseRepository courseRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> courseIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private long courseId;

    @BeforeEach
    void setUp() throws Exception {
        courseIds.clear();
        teacherNos.clear();
        usernames.clear();
        createAccount("admin_e05g", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e05g", "Passw0rd");
        long teacherId = createTeacher("T01943", "守护赵老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        courseId = createCourse("GE9103", teacherId);
    }

    @AfterEach
    void cleanup() {
        courseIds.forEach(courseRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e05g").ifPresent(accountRepository::delete);
    }

    @Test
    void publish_withoutEntryPeriodConfig_rejected6008() throws Exception {
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6008));
    }

    private void createAccount(String username, String password, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        usernames.add(username);
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
        if (csMajorId == null) {
            csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        }
                MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name
                                + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        teacherNos.add(generatedNo);
        usernames.add(generatedNo);
        return id;
    }

    private long createCourse(String courseNo, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        // 独立学期码 2099-2098-1:避开 dev 演示录入期预置(LE-09 验收后 2026-2027-1 已配置,6008 守卫不再触发)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"录入期守护课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2099-2098-1\""
                                + ",\"capacity\":60,\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        courseIds.add(id);
        return id;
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
