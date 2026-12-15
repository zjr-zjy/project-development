package com.fjut.jw;

import com.fjut.jw.course.internal.application.CourseService;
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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-06 课程选项与教师课程自测:选项默认当前学期、按学期过滤、教师只看本人课程、
 * 学期过滤、管理员无 teaching 权限、未登录 401。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseOptionsTeachingTest {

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

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS = List.of(
            "CS801", "CS802", "CS803", "CS804", "CS805", "CS806");

    private MockHttpSession adminSession;
    private String currentSemester;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdTeacherNos.clear();
        createdUsernames.clear();
        currentSemester = CourseService.currentSemester(LocalDate.now(ZoneId.of("Asia/Shanghai")));
        createAccount("admin_c06", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_c06", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        createdCourseIds.forEach(courseRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c06").ifPresent(accountRepository::delete);
    }

    @Test
    void options_defaultCurrentSemester() throws Exception {
        long teacherId = createTeacher("T01801", "选项张老师");
        long currentId = createCourse("CS801", "当前学期课程", teacherId, currentSemester);
        createCourse("CS802", "其他学期课程", teacherId, "2026-2027-2");

        createAccount("stu_c06", "Passw0rd", Role.STUDENT, 1);
        MockHttpSession session = login("stu_c06", "Passw0rd");

        mockMvc.perform(get("/api/courses/options")
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.id=='" + currentId + "')].courseNo").value("CS801"))
                .andExpect(jsonPath("$.data[?(@.courseNo=='CS802')]").isEmpty());
    }

    @Test
    void options_byExplicitSemester() throws Exception {
        long teacherId = createTeacher("T01802", "选项李老师");
        createCourse("CS803", "下学期课程", teacherId, "2026-2027-2");

        mockMvc.perform(get("/api/courses/options")
                        .session(adminSession)
                        .param("semester", "2026-2027-2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].courseNo").value("CS803"))
                .andExpect(jsonPath("$.data[0].id").isString())
                .andExpect(jsonPath("$.data[0].credits").value(3.0));
    }

    @Test
    void teaching_onlyOwnCourses() throws Exception {
        long ownTeacherId = createTeacher("T01801", "任教张老师");
        long otherTeacherId = createTeacher("T01802", "任教李老师");
        long ownId = createCourse("CS804", "本人课程", ownTeacherId, currentSemester);
        createCourse("CS805", "他人课程", otherTeacherId, currentSemester);

        // 教师联动账户初始密码为工号后 6 位(造数不传工号,回读自动生成工号登录)
        String ownTeacherNo = teacherRepository.findById(ownTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession teacherSession = login(ownTeacherNo,
                ownTeacherNo.substring(Math.max(0, ownTeacherNo.length() - 6)));

        MvcResult result = mockMvc.perform(get("/api/courses/teaching")
                        .session(teacherSession)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(String.valueOf(ownId)))
                .andExpect(jsonPath("$.data.items[0].capacity").value(60))
                .andExpect(jsonPath("$.data.items[0].selectedCount").value(0))
                .andExpect(jsonPath("$.data.items[0].remaining").value(60))
                .andExpect(jsonPath("$.data.items[0].status").value("待开放"))
                .andReturn();

        Course own = courseRepository.findById(ownId).orElseThrow();
        assertThat(own.getTeacherId()).isEqualTo(ownTeacherId);
    }

    @Test
    void teaching_semesterFilter() throws Exception {
        long teacherId = createTeacher("T01801", "任教王老师");
        createCourse("CS804", "本学期课程", teacherId, currentSemester);
        createCourse("CS806", "往期课程", teacherId, "2026-2027-2");

        // 教师联动账户初始密码为工号后 6 位(造数不传工号,回读自动生成工号登录)
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        MockHttpSession teacherSession = login(teacherNo,
                teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
        mockMvc.perform(get("/api/courses/teaching")
                        .session(teacherSession)
                        .param("semester", currentSemester)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].semester").value(currentSemester));
    }

    @Test
    void teaching_adminForbidden() throws Exception {
        mockMvc.perform(get("/api/courses/teaching")
                        .session(adminSession)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void options_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/courses/options"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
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
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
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
