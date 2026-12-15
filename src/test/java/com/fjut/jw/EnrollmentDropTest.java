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
 * D-04 退课与重选复用自测:退课释放名额并保留记录、重选复用不新增行、
 * 非本人/不存在/已退记录 5007、课程已截止退课窗口关闭 5005、成绩已录入 5006(fail-closed)、教师越权 403。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnrollmentDropTest {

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS = List.of("CS920", "CS921");

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        // 清理上次失败运行可能遗留的孤儿 grade 行(grade 行必须挂在选课记录上)
        jdbcTemplate.update(
                "DELETE g FROM grade g LEFT JOIN enrollment e ON g.enrollment_id = e.id WHERE e.id IS NULL");
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdEnrollmentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        createAccount("admin_d04", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_d04", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        // 先清理测试造数的 grade 行,再清理选课记录与主数据
        createdEnrollmentIds.forEach(id ->
                jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id = ?", id));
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
        accountRepository.findByUsername("admin_d04").ifPresent(accountRepository::delete);
    }

    @Test
    void drop_success_releasesSeatAndKeepsRecord() throws Exception {
        long teacherId = createTeacher("退课王老师");
        long courseId = createOpenCourse("CS920", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("退课甲");
        Long enrollmentId = enroll(student, courseId);

        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.enrollmentId").isString())
                .andExpect(jsonPath("$.data.released").value(true))
                .andExpect(jsonPath("$.data.remaining").value(60));

        assertThat(currentSelectedCount(courseId)).isZero();
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        Enrollment record = enrollmentRepository.findAll().get(0);
        assertThat(record.getStatus()).isEqualTo("已退");
        assertThat(record.getDropTime()).isNotNull();
    }

    @Test
    void drop_thenReEnroll_reusesRowWithoutNewInsert() throws Exception {
        long teacherId = createTeacher("退课李老师");
        long courseId = createOpenCourse("CS921", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("退课乙");
        Long enrollmentId = enroll(student, courseId);

        // 退课释放名额
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 重新选课:复用原记录,不新增行
        MvcResult reEnroll = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        Long reusedId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                reEnroll.getResponse().getContentAsString(), "$.data.enrollmentId"));

        assertThat(reusedId).isEqualTo(enrollmentId);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        Enrollment reused = enrollmentRepository.findById(enrollmentId).orElseThrow();
        assertThat(reused.getStatus()).isEqualTo("已选");
        assertThat(reused.getDropTime()).isNull();
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
    }

    @Test
    void drop_recordNotMineOrMissing_returns5007() throws Exception {
        long teacherId = createTeacher("退课张老师");
        long courseId = createOpenCourse("CS920", 60, teacherId);
        MockHttpSession owner = createAndLoginStudent("退课丙");
        MockHttpSession other = createAndLoginStudent("退课丁");
        Long enrollmentId = enroll(owner, courseId);

        // 非本人记录
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(other)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5007));

        // 不存在的记录
        mockMvc.perform(post("/api/enrollments/999999/drop")
                        .session(owner)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5007));

        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
    }

    @Test
    void drop_twice_returns5007() throws Exception {
        long teacherId = createTeacher("退课陈老师");
        long courseId = createOpenCourse("CS920", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("退课戊");
        Long enrollmentId = enroll(student, courseId);

        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 第二次退课:记录已不是"已选"
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5007));

        assertThat(currentSelectedCount(courseId)).isZero();
    }

    @Test
    void drop_gradeEntered_returns5006_failClosed() throws Exception {
        long teacherId = createTeacher("退课刘老师");
        long courseId = createOpenCourse("CS920", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("退课己");
        Long enrollmentId = enroll(student, courseId);
        Long studentId = createdStudentIds.get(createdStudentIds.size() - 1);

        // 模拟成绩已录入(grade 表由角色 E 管理,此处 JdbcTemplate 临时造数);
        // 必须用真实 (studentId, courseId),端口按二者查询;先清残留保证幂等
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id = ?", enrollmentId);
        jdbcTemplate.update(
                "INSERT INTO grade(enrollment_id, student_id, course_id, status) VALUES (?, ?, ?, '已录入')",
                enrollmentId, studentId, courseId);

        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5006));

        // 退课被拒:记录仍为已选,名额未释放
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        Enrollment record = enrollmentRepository.findById(enrollmentId).orElseThrow();
        assertThat(record.getStatus()).isEqualTo("已选");

        // 清理 grade 行,便于后续断言与清理
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id = ?", enrollmentId);

        // 成绩记录删除后可正常退课
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(currentSelectedCount(courseId)).isZero();
    }

    @Test
    void drop_courseClosed_returns5005() throws Exception {
        long teacherId = createTeacher("退课黄老师");
        long courseId = createOpenCourse("CS920", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("退课庚");
        Long enrollmentId = enroll(student, courseId);

        // 课程截止(开放选课→已截止):退课截止不晚于选课截止,窗口同步关闭
        mockMvc.perform(patch("/api/courses/" + courseId + "/status")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"已截止\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5005));

        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus())
                .isEqualTo("已选");
    }

    @Test
    void drop_teacherForbidden_returns403() throws Exception {
        long teacherId = createTeacher("退课周老师");
        mockMvc.perform(post("/api/enrollments/1/drop")
                        .session(teacherSession(teacherId))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private int currentSelectedCount(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getSelectedCount();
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
        Long enrollmentId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.enrollmentId"));
        createdEnrollmentIds.add(enrollmentId);
        return enrollmentId;
    }

    private MockHttpSession teacherSession(long teacherId) throws Exception {
        // 教师已由调用方 createTeacher 创建,此处仅登录;用户名=自动工号,初始密码为工号后 6 位
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        return login(teacherNo, teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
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

    private long createOpenCourse(String courseNo, int capacity, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"退课校验课程\",\"credits\":3.0"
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
        return id;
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
