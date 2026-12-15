package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-03 选课事务自测:成功选课扣减名额、重复选课 5004、已退记录重选复用不新增行、
 * 非在读 5001、课程未开放 5003、容量已满 5002 且失败回滚不泄漏名额、教师越权 403、未登录 401。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnrollmentEnrollTest {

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
    private CourseRepository courseRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdEnrollmentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        createAccount("admin_d03", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_d03", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        // 先清理选课记录与事件行,再清理被引用的主数据(表间无数据库外键,顺序仅为可读性);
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
        accountRepository.findByUsername("admin_d03").ifPresent(accountRepository::delete);
    }

    @Test
    void enroll_success_deductsCapacity() throws Exception {
        long teacherId = createTeacher("选课王老师");
        long courseId = createOpenCourse("CS901", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("选课甲");

        MvcResult result = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.enrollmentId").isString())
                .andExpect(jsonPath("$.data.status").value("已选"))
                .andExpect(jsonPath("$.data.remaining").value(59))
                .andReturn();

        Long enrollmentId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.enrollmentId"));
        createdEnrollmentIds.add(enrollmentId);

        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        Enrollment saved = enrollmentRepository.findById(enrollmentId).orElseThrow();
        assertThat(saved.getStudentId()).isNotNull();
        assertThat(saved.getCourseId()).isEqualTo(courseId);
        assertThat(saved.getStatus()).isEqualTo("已选");
        assertThat(saved.getDropTime()).isNull();
    }

    @Test
    void enroll_duplicate_returns5004_andNoSeatLeak() throws Exception {
        long teacherId = createTeacher("选课李老师");
        long courseId = createOpenCourse("CS902", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("选课乙");

        MvcResult first = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        createdEnrollmentIds.add(Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                first.getResponse().getContentAsString(), "$.data.enrollmentId")));

        mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5004));

        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
    }

    @Test
    void enroll_reenrollAfterDrop_reusesRowWithoutNewInsert() throws Exception {
        long teacherId = createTeacher("选课张老师");
        long courseId = createOpenCourse("CS903", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("选课丙");

        // 首次选课
        MvcResult first = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        Long enrollmentId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                first.getResponse().getContentAsString(), "$.data.enrollmentId"));
        createdEnrollmentIds.add(enrollmentId);
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);

        // 退课 API 由 D-04 交付,此处直接置为已退模拟退课结果(退课会释放名额);
        // 同时把选课时间回拨 1 小时,便于断言重选复用时选课时间被更新(DATETIME 为秒级精度)
        Enrollment record = enrollmentRepository.findById(enrollmentId).orElseThrow();
        record.setStatus(com.fjut.jw.enrollment.internal.domain.EnrollmentStatus.DROPPED.label());
        record.setDropTime(java.time.LocalDateTime.now());
        record.setEnrollTime(java.time.LocalDateTime.now().minusHours(1));
        enrollmentRepository.save(record);
        courseRepository.findById(courseId).ifPresent(course -> {
            course.setSelectedCount(0);
            courseRepository.save(course);
        });

        // 重新选课:复用原记录,不新增行,选课时间更新、退课时间清空
        MvcResult second = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.remaining").value(59))
                .andReturn();
        Long reusedId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                second.getResponse().getContentAsString(), "$.data.enrollmentId"));

        assertThat(reusedId).isEqualTo(enrollmentId);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        Enrollment reused = enrollmentRepository.findById(enrollmentId).orElseThrow();
        assertThat(reused.getStatus()).isEqualTo("已选");
        assertThat(reused.getDropTime()).isNull();
        assertThat(reused.getEnrollTime()).isAfter(java.time.LocalDateTime.now().minusHours(1));
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
    }

    @Test
    void enroll_suspendedStudent_returns5001() throws Exception {
        long teacherId = createTeacher("选课陈老师");
        long courseId = createOpenCourse("CS904", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("选课丁");

        // 学籍变更为休学(FR-STU-03,B-03 提供)
        mockMvc.perform(patch("/api/students/" + createdStudentIds.get(0) + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"休学\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5001));

        assertThat(currentSelectedCount(courseId)).isZero();
        assertThat(enrollmentRepository.count()).isZero();
    }

    @Test
    void enroll_courseNotOpen_returns5003() throws Exception {
        long teacherId = createTeacher("选课刘老师");
        long courseId = createCourse("CS905", 60, teacherId, "待开放");
        MockHttpSession student = createAndLoginStudent("选课戊");

        mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5003));

        assertThat(currentSelectedCount(courseId)).isZero();
        assertThat(enrollmentRepository.count()).isZero();
    }

    @Test
    void enroll_capacityFull_returns5002_andRollsBackSeat() throws Exception {
        long teacherId = createTeacher("选课黄老师");
        long courseId = createOpenCourse("CS906", 1, teacherId);
        MockHttpSession first = createAndLoginStudent("选课己");
        MockHttpSession second = createAndLoginStudent("选课庚");

        mockMvc.perform(post("/api/enrollments")
                        .session(first)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 容量 1,第二个学生提交必须被拒,且不占用名额
        mockMvc.perform(post("/api/enrollments")
                        .session(second)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5002));

        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
    }

    @Test
    void enroll_roleAndAuthGuard() throws Exception {
        long teacherId = createTeacher("选课周老师");
        long courseId = createOpenCourse("CS907", 60, teacherId);

        // 教师越权:403(造数同样不传工号,工号自动生成)
        MvcResult created = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"选课吴老师\",\"gender\":\"女\",\"collegeId\":\"" + csCollegeId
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

        mockMvc.perform(post("/api/enrollments")
                        .session(teacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 未登录:401
        mockMvc.perform(post("/api/enrollments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void enroll_missingCourseId_returns9000() throws Exception {
        MockHttpSession student = createAndLoginStudent("选课辛");

        mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    private int currentSelectedCount(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getSelectedCount();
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

    private long createCourse(String courseNo, int capacity, long teacherId, String status) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"选课校验课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
                                + ",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        if (!"待开放".equals(status)) {
            mockMvc.perform(patch("/api/courses/" + id + "/status")
                            .session(adminSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + status + "\"}")
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0));
        }
        return id;
    }

    private long createOpenCourse(String courseNo, int capacity, long teacherId) throws Exception {
        return createCourse(courseNo, capacity, teacherId, "开放选课");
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
        String initialPassword = generatedNo.substring(generatedNo.length() - 6);
        return login(generatedNo, initialPassword);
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
