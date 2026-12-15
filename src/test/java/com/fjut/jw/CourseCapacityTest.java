package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-04 容量设置与调低校验(重算人数)自测:容量低于已选人数 4002、等于/高于可改、
 * 重算人数返回有效选课计数并写回、退课计数联动重算、无选课重算为 0、教师越权 403。
 * 造数走真实链路:学生 REST 选课(D-03 事务内 reserveSeat),重算走 EnrollmentStatsPort(D-01)。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseCapacityTest {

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
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    private static final List<String> TEST_COURSE_NOS = List.of("CS901", "CS902", "CS903");

    private MockHttpSession adminSession;
    private long lastTeacherId;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(c -> enrollmentRepository.findAll().stream()
                        .filter(e -> e.getCourseId().equals(c.getId()))
                        .forEach(enrollmentRepository::delete));
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        lastTeacherId = 0;
        createAccount("admin_c04", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_c04", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        // LE-01 集成修复后真实选课链路会同步创建待录入成绩行,成绩清理需覆盖全部测试选课
        jdbcTemplate.update("DELETE g FROM grade g JOIN enrollment e ON g.enrollment_id = e.id");
        enrollmentRepository.findAll().stream()
                .filter(e -> createdCourseIds.contains(e.getCourseId()))
                .forEach(enrollmentRepository::delete);
        createdCourseIds.forEach(courseRepository::deleteById);
        createdStudentIds.forEach(studentRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c04").ifPresent(accountRepository::delete);
    }

    @Test
    void update_capacityBelowSelected_returns4002() throws Exception {
        long courseId = createOpenCourseWithEnrollments("CS901", 10, 2);

        mockMvc.perform(put("/api/courses/" + courseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("容量调低课程", 1, lastTeacherId))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4002))
                .andExpect(jsonPath("$.message").value("容量不得低于已选人数,当前已选 2 人"));

        // 失败后容量不变
        assertThat(courseRepository.findById(courseId).orElseThrow().getCapacity()).isEqualTo(10);

        // 等于已选人数可改
        mockMvc.perform(put("/api/courses/" + courseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("容量调低课程", 2, lastTeacherId))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(courseRepository.findById(courseId).orElseThrow().getCapacity()).isEqualTo(2);
    }

    @Test
    void recount_returnsActiveCountAndRemaining() throws Exception {
        long courseId = createOpenCourseWithEnrollments("CS902", 10, 2);

        mockMvc.perform(post("/api/courses/" + courseId + "/recount")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.selectedCount").value(2))
                .andExpect(jsonPath("$.data.remaining").value(8));

        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isEqualTo(2);
    }

    @Test
    void recount_excludesDroppedRecords() throws Exception {
        // 不依赖 D-04 退课接口:两人选课后,测试层把其中一条记录置为"已退"(D-04 交付后的终态),
        // 验证端口只统计"已选";同一学生同一课程唯一约束不允许另插一条已退记录。
        long courseId = createOpenCourseWithEnrollments("CS903", 10, 2);
        // 第二个造数学生的生成学号(createdStudentNos 末位),替代旧固定学号定位账户 refId
        String secondStudentNo = createdStudentNos.get(createdStudentNos.size() - 1);
        Enrollment dropped = enrollmentRepository.findAll().stream()
                .filter(e -> e.getCourseId().equals(courseId))
                .filter(e -> e.getStudentId().equals(refIdOf(secondStudentNo)))
                .findFirst()
                .orElseThrow();
        dropped.setStatus("已退");
        dropped.setDropTime(java.time.LocalDateTime.now());
        enrollmentRepository.save(dropped);

        mockMvc.perform(post("/api/courses/" + courseId + "/recount")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.selectedCount").value(1))
                .andExpect(jsonPath("$.data.remaining").value(9));
    }

    @Test
    void recount_zeroWhenNoEnrollment() throws Exception {
        long teacherId = createTeacher();
        long courseId = createCourse("CS903", 30, teacherId, "开放选课");

        mockMvc.perform(post("/api/courses/" + courseId + "/recount")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.selectedCount").value(0))
                .andExpect(jsonPath("$.data.remaining").value(30));
    }

    @Test
    void recount_teacherForbidden() throws Exception {
        long teacherId = createTeacher();
        // 不传工号由后端自动生成,回读生成工号登录;关联账户初始密码为工号后 6 位
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        MockHttpSession teacherSession = login(teacherNo,
                teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
        mockMvc.perform(post("/api/courses/1/recount")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private long createOpenCourseWithEnrollments(String courseNo, int capacity, int enrollCount) throws Exception {
        long teacherId = createTeacher();
        long courseId = createCourse(courseNo, capacity, teacherId, "开放选课");
        for (int i = 1; i <= enrollCount; i++) {
            String generatedNo = createStudent("容量学生" + String.format("%02d", i));
            // 学生联动账户初始密码为学号后 6 位
            MockHttpSession studentSession = login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
            mockMvc.perform(post("/api/enrollments")
                            .session(studentSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"courseId\":\"" + courseId + "\"}")
                            .with(csrf().asHeader()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0));
        }
        return courseId;
    }

    private long refIdOf(String username) {
        return accountRepository.findByUsername(username).orElseThrow().getRefId();
    }

    private long createTeacher() throws Exception {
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
                        .content("{\"name\":\"容量张老师"
                                + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\","
                                + "\"department\":\"网络工程系\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        lastTeacherId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        String generatedNo = teacherRepository.findById(lastTeacherId).orElseThrow().getTeacherNo();
        createdTeacherNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        return lastTeacherId;
    }

    private long createCourse(String courseNo, int capacity, long teacherId, String status) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"容量校验课程\",\"credits\":3.0"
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

    private String createStudent(String name) throws Exception {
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
        return generatedNo;
    }

    private String updateBody(String name, int capacity, long teacherId) {
        return "{\"name\":\"" + name + "\",\"credits\":3.0,\"hours\":48,\"category\":\"必修\","
                + "\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}";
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
