package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-02 可选课程查询自测:仅返回开放选课课程、关键字/类别/学期过滤、余量展示、
 * 本人已选标记(已退不标记)、教师越权 403、未登录 401。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnrollmentAvailableTest {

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
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private EnrollmentEventRepository eventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS = List.of(
            "CS910", "CS911", "CS912", "CS913");

    private MockHttpSession adminSession;
    private MockHttpSession studentSession;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        createAccount("admin_d02", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_d02", "Passw0rd");

        long teacherId = createTeacher("可选王老师");
        // 两门开放选课 + 一门已截止 + 一门其他学期,名称统一带"可选查询"关键字便于过滤断言
        createCourse("CS910", "可选查询网络原理", "必修", "2026-2027-1", "开放选课", teacherId, 60);
        createCourse("CS911", "可选查询数据结构", "选修", "2026-2027-1", "开放选课", teacherId, 3);
        createCourse("CS912", "可选查询编译原理", "必修", "2026-2027-1", "已截止", teacherId, 60);
        createCourse("CS913", "可选查询操作系统", "必修", "2026-2027-2", "开放选课", teacherId, 60);

        studentSession = createAndLoginStudent("可选甲");
    }

    @AfterEach
    void cleanup() {
        // LE-01 集成修复后真实选课链路会同步创建待录入成绩行,成绩清理需覆盖全部测试选课
        jdbcTemplate.update("DELETE g FROM grade g JOIN enrollment e ON g.enrollment_id = e.id");
        enrollmentRepository.deleteAll();
        eventRepository.deleteAll();
        createdCourseIds.forEach(courseRepository::deleteById);
        createdStudentIds.forEach(studentRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdStudentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(studentRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_d02").ifPresent(accountRepository::delete);
    }

    @Test
    void available_onlyOpenCoursesWithFilters() throws Exception {
        // 全部本学期"可选查询"课程:仅开放选课出现,已截止不出现
        mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "可选查询")
                        .param("semester", "2026-2027-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].courseId").isString())
                .andExpect(jsonPath("$.data.items[0].capacity").value(60))
                .andExpect(jsonPath("$.data.items[0].remaining").value(60))
                .andExpect(jsonPath("$.data.items[0].teacherName").value("可选王老师"))
                .andExpect(jsonPath("$.data.items[*].enrolled").value(
                        org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is(false))));

        // 类别过滤
        mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "可选查询")
                        .param("semester", "2026-2027-1")
                        .param("category", "选修"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("可选查询数据结构"))
                .andExpect(jsonPath("$.data.items[0].remaining").value(3));

        // 跨学期过滤
        mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "可选查询")
                        .param("semester", "2026-2027-2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("可选查询操作系统"));
    }

    @Test
    void available_marksEnrolledCourses_onlyActiveStatus() throws Exception {
        // 先查列表拿到 CS910 的课程 ID
        MvcResult list = mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "网络原理"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andReturn();
        String courseId = com.jayway.jsonpath.JsonPath.read(
                list.getResponse().getContentAsString(), "$.data.items[0].courseId");

        // 选课后列表标记 enrolled=true
        mockMvc.perform(post("/api/enrollments")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "网络原理"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].enrolled").value(true))
                .andExpect(jsonPath("$.data.items[0].remaining").value(59));

        // 退课 API 由 D-04 交付,此处置为已退模拟;已退记录不标记 enrolled
        Enrollment record = enrollmentRepository.findAll().get(0);
        record.setStatus(EnrollmentStatus.DROPPED.label());
        enrollmentRepository.save(record);
        courseRepository.findAll().stream()
                .filter(c -> c.getCourseNo().equals("CS910"))
                .forEach(c -> {
                    c.setSelectedCount(0);
                    courseRepository.save(c);
                });

        mockMvc.perform(get("/api/enrollments/available")
                        .session(studentSession)
                        .param("keyword", "网络原理"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].enrolled").value(false))
                .andExpect(jsonPath("$.data.items[0].remaining").value(60));
    }

    @Test
    void available_roleAndAuthGuard() throws Exception {
        // 教师越权:403(造数不传工号,工号自动生成)
        MvcResult created = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"可选李老师\",\"gender\":\"女\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long createdTeacherId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                created.getResponse().getContentAsString(), "$.data.id"));
        String createdTeacherNo = teacherRepository.findById(createdTeacherId).orElseThrow().getTeacherNo();
        createdTeacherNos.add(createdTeacherNo);
        createdUsernames.add(createdTeacherNo);
        // 关联账户初始密码为工号后 6 位
        MockHttpSession teacher = login(createdTeacherNo,
                createdTeacherNo.substring(Math.max(0, createdTeacherNo.length() - 6)));

        mockMvc.perform(get("/api/enrollments/available")
                        .session(teacher))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 未登录:401
        mockMvc.perform(get("/api/enrollments/available"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    private long createTeacher(String name) throws Exception {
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

    private void createCourse(String courseNo, String name, String category, String semester,
                              String status, long teacherId, int capacity) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name + "\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"" + category + "\",\"semester\":\"" + semester + "\""
                                + ",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        // 按 C-03 状态机走合法路径:待开放→开放选课→已截止→已结课;待开放→停用
        for (String step : transitionPath(status)) {
            mockMvc.perform(patch("/api/courses/" + id + "/status")
                            .session(adminSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + step + "\"}")
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0));
        }
    }

    /** 目标状态的合法流转路径(与 C-03 流转矩阵一致) */
    private List<String> transitionPath(String status) {
        return switch (status) {
            case "开放选课" -> List.of("开放选课");
            case "已截止" -> List.of("开放选课", "已截止");
            case "已结课" -> List.of("开放选课", "已截止", "已结课");
            case "停用" -> List.of("停用");
            default -> List.of();
        };
    }

    private MockHttpSession createAndLoginStudent(String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNo\":\"\",\"name\":\"" + name
                                + "\",\"gender\":\"男\",\"className\":\"网工2401\",\"major\":\"网络工程\""
                                + ",\"gradeYear\":2024,\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\""
                                + ",\"collegeNo\":\"01\",\"majorNo\":\"0103\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdStudentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        createdStudentNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        // 关联账户初始密码为学号后 6 位
        return login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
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
