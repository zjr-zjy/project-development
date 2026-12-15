package com.fjut.jw;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-05 我的选课与名单自测:我的选课仅含已选记录且课程信息完整、学期过滤、
 * 名单教师限本人课程(他人课程 403)、管理员任意课程、keyword 过滤、
 * 名单导出仅管理员(CSV)并留审计、EnrollmentApi 供 C/E 的计数/名单/有效性查询。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnrollmentRosterTest {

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
    private EnrollmentApi enrollmentApi;

    @Autowired
    private CourseApi courseApi;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private static final List<String> TEST_COURSE_NOS = List.of("CS940", "CS941");

    private MockHttpSession adminSession;
    private MockHttpSession studentSession;
    /** setUp 自动生成学号的学生(名单/导出/EnrollmentApi 断言使用生成学号) */
    private String studentNo;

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
        createAccount("admin_d05", "12345678a", Role.ADMIN, 1);
        adminSession = login("admin_d05", "12345678a");

        long teacherId = createTeacher("名单王老师");
        createOpenCourse("CS940", "名单校验课程甲", 60, teacherId);
        createOpenCourse("CS941", "名单校验课程乙", 60, teacherId);
        studentSession = createAndLoginStudent("名单甲");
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
        accountRepository.findByUsername("admin_d05").ifPresent(accountRepository::delete);
    }

    @Test
    void myEnrollments_listsActiveWithCourseInfo_andExcludesDropped() throws Exception {
        long courseA = findCourseIdByNo("CS940");
        long courseB = findCourseIdByNo("CS941");
        enroll(studentSession, courseA);
        Long courseBEnrollment = enroll(studentSession, courseB);

        // 退掉课程乙(退课 API 已由 D-04 交付)
        mockMvc.perform(post("/api/enrollments/" + courseBEnrollment + "/drop")
                        .session(studentSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 我的选课:仅显示课程甲(已退不显示),课程信息完整
        mockMvc.perform(get("/api/enrollments/my")
                        .session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].courseNo").value("CS940"))
                .andExpect(jsonPath("$.data.items[0].name").value("名单校验课程甲"))
                .andExpect(jsonPath("$.data.items[0].credits").value(3.0))
                .andExpect(jsonPath("$.data.items[0].teacherName").value("名单王老师"))
                .andExpect(jsonPath("$.data.items[0].semester").value("2026-2027-1"))
                .andExpect(jsonPath("$.data.items[0].status").value("已选"))
                .andExpect(jsonPath("$.data.items[0].enrollmentId").isString())
                .andExpect(jsonPath("$.data.items[0].enrollTime").isNotEmpty());

        // 学期过滤:无该学期记录时返回空
        mockMvc.perform(get("/api/enrollments/my")
                        .session(studentSession)
                        .param("semester", "2025-2026-2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void roster_adminSeesAll_withKeywordFilter() throws Exception {
        long courseA = findCourseIdByNo("CS940");
        enroll(studentSession, courseA);

        // 管理员查看名单
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].studentNo").value(studentNo))
                .andExpect(jsonPath("$.data.items[0].studentName").value("名单甲"))
                .andExpect(jsonPath("$.data.items[0].className").value("网工2401"));

        // keyword 按学号过滤:命中
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(adminSession)
                        .param("keyword", studentNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        // keyword 不命中
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(adminSession)
                        .param("keyword", "不存在的学号"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    void roster_teacherOnlyOwnCourse() throws Exception {
        long courseA = findCourseIdByNo("CS940");
        long courseB = findCourseIdByNo("CS941");
        enroll(studentSession, courseA);

        // 本课程任课教师:可看名单(setUp 创建的名单王老师,工号自动生成,从清理列表取)
        String ownerNo = createdTeacherNos.get(0);
        MockHttpSession owner = login(ownerNo, "12345678a");
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1));

        // 其他教师(另一门课的任课教师):查看非本人课程 403
        // (CS941 的任课教师仍是名单王老师,这里构造第二个教师验证越权)
        createTeacher("名单李老师");
        String otherNo = createdTeacherNos.get(createdTeacherNos.size() - 1);
        MockHttpSession other = login(otherNo, "12345678a");
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(other))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void roster_studentForbidden_anonymousUnauthorized() throws Exception {
        long courseA = findCourseIdByNo("CS940");

        // 学生访问名单:403
        mockMvc.perform(get("/api/enrollments/course/" + courseA)
                        .session(studentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 未登录:401
        mockMvc.perform(get("/api/enrollments/course/" + courseA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void export_adminCsv_teacherForbidden() throws Exception {
        long courseA = findCourseIdByNo("CS940");
        enroll(studentSession, courseA);

        // 管理员导出:xlsx 工作簿含表头与学生行(布局留白版)
        MvcResult result = mockMvc.perform(get("/api/enrollments/course/" + courseA + "/export")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(bytes))) {
            org.apache.poi.ss.usermodel.Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("学号");
            assertThat(sheet.getRow(0).getCell(3).getStringCellValue()).isEqualTo("选课时间");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo(studentNo);
            assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("名单甲");
        }

        // 教师导出:403(导出仅管理员,setUp 创建的名单王老师,工号自动生成)
        String ownerNo = createdTeacherNos.get(0);
        MockHttpSession owner = login(ownerNo, "12345678a");
        mockMvc.perform(get("/api/enrollments/course/" + courseA + "/export")
                        .session(owner))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void enrollmentApi_servesCountRosterAndActiveCheck() throws Exception {
        long courseA = findCourseIdByNo("CS940");
        enroll(studentSession, courseA);
        Long studentId = createdStudentIds.get(createdStudentIds.size() - 1);

        // 供 C-04 重算人数
        assertThat(enrollmentApi.countActiveByCourse(courseA)).isEqualTo(1);

        // 供 E-03/E-04 名单初始化
        List<EnrollmentStudentDto> roster = enrollmentApi.listActiveStudents(courseA);
        assertThat(roster).hasSize(1);
        assertThat(roster.get(0).studentNo()).isEqualTo(studentNo);
        assertThat(roster.get(0).studentName()).isEqualTo("名单甲");
        assertThat(roster.get(0).className()).isEqualTo("网工2401");

        // 供成绩录入前有效性校验
        assertThat(enrollmentApi.isActive(studentId, courseA)).isTrue();
        assertThat(enrollmentApi.isActive(studentId, findCourseIdByNo("CS941"))).isFalse();
    }

    private Long enroll(MockHttpSession student, long courseId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.enrollmentId"));
    }

    private long findCourseIdByNo(String courseNo) {
        return courseRepository.findAll().stream()
                .filter(c -> c.getCourseNo().equals(courseNo))
                .findFirst().orElseThrow().getId();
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
        createdTeacherNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        return id;
    }

    private void createOpenCourse(String courseNo, String name, int capacity, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name + "\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
                                + ",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        mockMvc.perform(patch("/api/courses/" + id + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"开放选课\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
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
        studentNo = generatedNo;
        return login(generatedNo, "12345678a");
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
