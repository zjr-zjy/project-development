package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-05 成绩发布自测:
 * 发布成功写入 published_at 且状态保留原值(经管理员确认口径)、发布审计落库、
 * 名单完整性 6003(含未完成人数)、录入期 6008(未开始的学期)、教师归属 403、角色与登录守卫。
 * 学期 2026-2027-1 配置为当前处于录入期;学期 2099-2100-1 配置为未来时段。
 */
@SpringBootTest(properties = {
        "jw.grade.entry-periods.[2026-2027-1].start=2026-01-01 00:00:00",
        "jw.grade.entry-periods.[2026-2027-1].end=2099-01-01 00:00:00",
        "jw.grade.entry-periods.[2099-2100-1].start=2099-01-01 00:00:00",
        "jw.grade.entry-periods.[2099-2100-1].end=2099-12-31 23:59:59"
})
@AutoConfigureMockMvc
class GradePublishTest {

    private static final long TEST_ID_BASE = 910000L;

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
    private GradeRepository gradeRepository;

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

    @MockBean
    private EnrollmentApi enrollmentApi;

    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> studentIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private long teacherId;
    private long courseId;
    private long futureSemesterCourseId;

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e05", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e05", "Passw0rd");

        teacherId = createTeacher("发布陈老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        courseId = createCourse("GE9101", teacherId, "2026-2027-1");
        futureSemesterCourseId = createCourse("GE9102", teacherId, "2099-2100-1");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_PUBLISH'");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e05").ifPresent(accountRepository::delete);
    }

    @Test
    void publish_success_setsPublishedAt_keepsStatusAndScores() throws Exception {
        Grade entered = insertGrade(910031L, 910021L, courseId, new BigDecimal("88.5"), "已录入");
        Grade absent = insertGrade(910032L, 910022L, courseId, null, "缺考");
        Grade deferred = insertGrade(910033L, 910023L, courseId, null, "缓考");
        mockRoster(courseId);

        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(3));

        Grade afterEntered = gradeRepository.findById(entered.getId()).orElseThrow();
        assertThat(afterEntered.getPublishedAt()).isNotNull();
        assertThat(afterEntered.getStatus()).isEqualTo("已录入");
        assertThat(afterEntered.getScore()).isEqualByComparingTo("88.5");
        Grade afterAbsent = gradeRepository.findById(absent.getId()).orElseThrow();
        assertThat(afterAbsent.getPublishedAt()).isNotNull();
        assertThat(afterAbsent.getStatus()).isEqualTo("缺考");
        Grade afterDeferred = gradeRepository.findById(deferred.getId()).orElseThrow();
        assertThat(afterDeferred.getPublishedAt()).isNotNull();
        assertThat(afterDeferred.getStatus()).isEqualTo("缓考");

        // 发布审计(@Audited)落库
        Long auditRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE_PUBLISH'", Long.class);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);
    }

    @Test
    void publish_incomplete_returns6003_andRollsBack() throws Exception {
        Grade entered = insertGrade(910034L, 910024L, courseId, new BigDecimal("91.0"), "已录入");
        Grade pending = insertGrade(910035L, 910025L, courseId, null, "待录入");
        when(enrollmentApi.listActiveStudents(eq(courseId))).thenReturn(List.of(
                new EnrollmentStudentDto(910034L, 910024L, "3248940001", "发布学生甲", "网工2401"),
                new EnrollmentStudentDto(910035L, 910025L, "3248940002", "发布学生乙", "网工2401")));

        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6003))
                .andExpect(jsonPath("$.message").value("存在 1 名学生未录入成绩"));

        // 整体回滚:已录入的也不被发布
        assertThat(gradeRepository.findById(entered.getId()).orElseThrow().getPublishedAt()).isNull();
        assertThat(gradeRepository.findById(pending.getId()).orElseThrow().getPublishedAt()).isNull();
    }

    @Test
    void publish_missingGradeRow_returns6003() throws Exception {
        insertGrade(910036L, 910026L, courseId, new BigDecimal("80.0"), "已录入");
        // 名单含 2 条有效选课,但第二条无成绩记录(事件消费缺失的极端场景)
        when(enrollmentApi.listActiveStudents(eq(courseId))).thenReturn(List.of(
                new EnrollmentStudentDto(910036L, 910026L, "3248940001", "发布学生甲", "网工2401"),
                new EnrollmentStudentDto(910037L, 910027L, "3248940002", "发布学生乙", "网工2401")));

        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6003))
                .andExpect(jsonPath("$.message").value("存在 1 名学生未录入成绩"));
    }

    @Test
    void publish_entryPeriodNotStarted_returns6008() throws Exception {
        mockMvc.perform(post("/api/grades/course/" + futureSemesterCourseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6008));
    }

    @Test
    void publish_notOwner_returns403() throws Exception {
        long otherTeacherId = createTeacher("发布刘老师");
        String otherNo = teacherRepository.findById(otherTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession otherTeacher = login(otherNo, otherNo.substring(Math.max(0, otherNo.length() - 6)));

        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(otherTeacher)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());
    }

    @Test
    void publish_roleAndAuthGuard() throws Exception {
        // 管理员发布:403(发布仅教师)
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 学生:403
        MockHttpSession student = createAndLoginStudent("发布学生丙");
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 未登录:401(携带 CSRF 头,无会话)
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId,
                              BigDecimal score, String status) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
        grade.setScore(score);
        grade.setStatus(status);
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(enrollmentId);
        return gradeRepository.findById(grade.getId()).orElseThrow();
    }

    private void mockRoster(long courseId) {
        when(enrollmentApi.listActiveStudents(eq(courseId))).thenReturn(List.of(
                new EnrollmentStudentDto(910031L, 910021L, "3248940001", "发布学生甲", "网工2401"),
                new EnrollmentStudentDto(910032L, 910022L, "3248940002", "发布学生乙", "网工2401"),
                new EnrollmentStudentDto(910033L, 910023L, "3248940003", "发布学生丙", "网工2401")));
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
        teacherNos.add(generatedNo);
        usernames.add(generatedNo);
        return id;
    }

    private long createCourse(String courseNo, long teacherId, String semester) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩发布课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"" + semester + "\""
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
        studentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        usernames.add(generatedNo);
        return login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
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
