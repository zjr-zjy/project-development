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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-02 课程 CRUD 与查询自测:新增初始待开放、唯一键 4001、任课教师不可用 4004、
 * 学分学时不合法 4005、组合筛选分页与余量计算、编号学期不可修改、学生越权拒绝。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseAdminTest {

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
    private static final List<String> TEST_COURSE_NOS = List.of(
            "CS101", "CS102", "CS103", "CS104", "CS105", "CS201", "CS202", "CS203", "CS301", "CS401");

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftoverCourses();
        createdCourseIds.clear();
        createdTeacherNos.clear();
        createdUsernames.clear();
        createAccount("admin_c02", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_c02", "Passw0rd");
    }

    private void cleanLeftoverCourses() {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
    }

    @AfterEach
    void cleanup() {
        createdCourseIds.forEach(courseRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c02").ifPresent(accountRepository::delete);
    }

    @Test
    void createCourse_initialPendingOpenAndZeroCount() throws Exception {
        long teacherId = createTeacher("T01401", "课程王老师");
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS101", "计算机网络", "3.5", 48, "必修",
                                "2026-2027-1", 60, teacherId, "TCP/IP 协议与网络编程"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isString())
                .andReturn();

        long courseId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(courseId);
        Course course = courseRepository.findById(courseId).orElseThrow();
        assertThat(course.getStatus()).isEqualTo("待开放");
        assertThat(course.getSelectedCount()).isZero();
        assertThat(course.getCourseNo()).isEqualTo("CS101");
        assertThat(course.getSemester()).isEqualTo("2026-2027-1");
    }

    @Test
    void createCourse_duplicateNoSemester_returns4001() throws Exception {
        long teacherId = createTeacher("T01402", "课程李老师");
        createCourse("CS102", "数据结构", teacherId, "2026-2027-1");

        mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS102", "数据结构(重修班)", "3.0", 48, "必修",
                                "2026-2027-1", 50, teacherId, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4001));
    }

    @Test
    void createCourse_sameNoDifferentSemester_ok() throws Exception {
        long teacherId = createTeacher("T01403", "课程张老师");
        createCourse("CS103", "操作系统", teacherId, "2026-2027-1");

        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS103", "操作系统", "4.0", 64, "必修",
                                "2026-2027-2", 60, teacherId, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        createdCourseIds.add(Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id")));
    }

    @Test
    void createCourse_teacherUnavailable_returns4004() throws Exception {
        mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS104", "软件工程", "3.0", 48, "选修",
                                "2026-2027-1", 50, 999999L, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4004));
    }

    @Test
    void createCourse_creditsOutOfRange_returns4005() throws Exception {
        long teacherId = createTeacher("T01404", "课程陈老师");
        mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS105", "编译原理", "11.0", 48, "必修",
                                "2026-2027-1", 50, teacherId, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4005));
    }

    /**
     * M3 审查修复回归:hours 无 @Positive,0/负数由服务层返回 4005 而非 9000。
     */
    @Test
    void createCourse_hoursInvalid_returns4005() throws Exception {
        long teacherId = createTeacher("T01404", "课程陈老师");
        mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS105", "编译原理", "3.0", 0, "必修",
                                "2026-2027-1", 50, teacherId, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4005));
    }

    @Test
    void listCourses_filtersPaginationAndRemaining() throws Exception {
        long teacherId = createTeacher("T01405", "课程刘老师");
        createCourse("CS201", "数据库原理 filtrA", teacherId, "2026-2027-1");
        createCourse("CS202", "计算机组成 filtrA", teacherId, "2026-2027-1");
        createCourse("CS203", "数据库原理 filtrB", teacherId, "2026-2027-2");

        mockMvc.perform(get("/api/courses")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("semester", "2026-2027-1")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].remaining").value(60))
                .andExpect(jsonPath("$.data.items[0].selectedCount").value(0))
                .andExpect(jsonPath("$.data.items[0].teacherName").value("课程刘老师"))
                .andExpect(jsonPath("$.data.items[0].status").value("待开放"))
                .andExpect(jsonPath("$.data.items[0].id").isString());

        mockMvc.perform(get("/api/courses")
                        .session(adminSession)
                        .param("courseNo", "CS203")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].semester").value("2026-2027-2"));
    }

    @Test
    void updateCourse_ignoresCourseNoAndSemesterChange() throws Exception {
        long teacherId = createTeacher("T01406", "课程黄老师");
        long courseId = createCourse("CS301", "机器学习", teacherId, "2026-2027-1");

        mockMvc.perform(put("/api/courses/" + courseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("CS999", "2026-2027-2", "机器学习导论", "3.0", 56,
                                "选修", 80, teacherId, "机器学习基础"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        Course after = courseRepository.findById(courseId).orElseThrow();
        assertThat(after.getCourseNo()).isEqualTo("CS301");
        assertThat(after.getSemester()).isEqualTo("2026-2027-1");
        assertThat(after.getName()).isEqualTo("机器学习导论");
        assertThat(after.getCategory()).isEqualTo("选修");
        assertThat(after.getCapacity()).isEqualTo(80);
        assertThat(after.getHours()).isEqualTo(56);
    }

    @Test
    void studentRole_forbiddenOnCourseAdmin() throws Exception {
        createAccount("stu_c02", "Passw0rd", Role.STUDENT, 1);
        MockHttpSession session = login("stu_c02", "Passw0rd");
        mockMvc.perform(get("/api/courses")
                        .session(session)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        mockMvc.perform(post("/api/courses")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("CS401", " unauthorized", "3.0", 48, "必修",
                                "2026-2027-1", 50, 1L, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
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
                        .content(createBody(courseNo, name, "3.0", 48, "必修", semester, 60, teacherId, ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        return id;
    }

    private String createBody(String courseNo, String name, String credits, int hours, String category,
                              String semester, int capacity, long teacherId, String description) {
        return "{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name + "\",\"credits\":" + credits
                + ",\"hours\":" + hours + ",\"category\":\"" + category + "\",\"semester\":\"" + semester
                + "\",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId
                + ",\"description\":\"" + description + "\"}";
    }

    private String updateBody(String courseNo, String semester, String name, String credits, int hours,
                              String category, int capacity, long teacherId, String description) {
        return "{\"courseNo\":\"" + courseNo + "\",\"semester\":\"" + semester + "\",\"name\":\"" + name
                + "\",\"credits\":" + credits + ",\"hours\":" + hours + ",\"category\":\"" + category
                + "\",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId
                + ",\"description\":\"" + description + "\"}";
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
