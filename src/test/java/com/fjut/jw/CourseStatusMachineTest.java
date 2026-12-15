package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-03 课程状态机自测:合法流转链、非法流转 4003、重新开放选课要求在职教师 4004、
 * 非字典状态值 9000、教师越权 403。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseStatusMachineTest {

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

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS =
            List.of("CS601", "CS602", "CS603", "CS604");

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdTeacherNos.clear();
        createdUsernames.clear();
        createAccount("admin_c03", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_c03", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        createdCourseIds.forEach(courseRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c03").ifPresent(accountRepository::delete);
    }

    @Test
    void legalTransitionChain_endToEnd() throws Exception {
        long teacherId = createTeacher("T01501", "状态机张老师");
        long courseId = createCourse("CS601", "状态机课程", teacherId, "2026-2027-1");

        // 待开放 → 开放选课 → 已截止 → 已结课 → 停用 → 待开放
        changeStatusOk(courseId, "开放选课");
        assertThat(currentStatus(courseId)).isEqualTo("开放选课");
        changeStatusOk(courseId, "已截止");
        changeStatusOk(courseId, "已结课");
        changeStatusOk(courseId, "停用");
        changeStatusOk(courseId, "待开放");
        assertThat(currentStatus(courseId)).isEqualTo("待开放");
    }

    @Test
    void illegalTransition_returns4003() throws Exception {
        long teacherId = createTeacher("T01502", "状态机李老师");
        long courseId = createCourse("CS602", "非法流转课程", teacherId, "2026-2027-1");

        // 待开放 → 已结课:非法
        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"已结课\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4003))
                .andExpect(jsonPath("$.message").value("课程当前状态[待开放]不可流转到[已结课]"));

        // 待开放 → 待开放:非法(矩阵不含自环)
        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"待开放\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4003));
        assertThat(currentStatus(courseId)).isEqualTo("待开放");
    }

    @Test
    void reopenWithSuspendedTeacher_returns4004() throws Exception {
        long teacherId = createTeacher("T01503", "状态机王老师");
        long courseId = createCourse("CS603", "停用教师课程", teacherId, "2026-2027-1");

        changeStatusOk(courseId, "开放选课");
        long teacherPk = currentTeacherId(courseId);
        mockMvc.perform(patch("/api/teachers/" + teacherPk + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"停用\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        changeStatusOk(courseId, "已截止");

        // 教师已停用:已截止 → 开放选课 被拒绝,需先改派教师
        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"开放选课\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4004));
        assertThat(currentStatus(courseId)).isEqualTo("已截止");
    }

    @Test
    void unknownStatusValue_returns9000() throws Exception {
        long teacherId = createTeacher("T01504", "状态机陈老师");
        long courseId = createCourse("CS604", "非法状态值课程", teacherId, "2026-2027-1");

        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"取消\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
        assertThat(currentStatus(courseId)).isEqualTo("待开放");
    }

    @Test
    void teacherRole_forbiddenOnStatusChange() throws Exception {
        createAccount("tea_c03", "Passw0rd", Role.TEACHER, 1);
        MockHttpSession session = login("tea_c03", "Passw0rd");
        mockMvc.perform(patch("/api/courses/1/status")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"开放选课\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private void changeStatusOk(long courseId, String status) throws Exception {
        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"" + status + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private String currentStatus(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getStatus();
    }

    private long currentTeacherId(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getTeacherId();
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
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        createdTeacherNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        return id;
    }

    private long createCourse(String courseNo, String name, long teacherId, String semester) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name
                                + "\",\"credits\":3.0,\"hours\":48,\"category\":\"必修\",\"semester\":\""
                                + semester + "\",\"capacity\":60,\"teacherId\":" + teacherId
                                + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        return id;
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
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
