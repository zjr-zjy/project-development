package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeChangeLog;
import com.fjut.jw.grade.internal.infrastructure.GradeChangeLogRepository;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-07 已发布成绩修改与留痕自测:
 * 管理员改分成功(重算绩点+published_at 不变+recorded_at 更新)、grade_change_log 前后值/原因/操作人完整、
 * 审计落库、改缺考清空分数、原因不足 5 字 9000、版本冲突 6004、未发布 6009、范围 6001、记录不存在 6002、角色矩阵。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeAdminModifyTest {

    private static final long TEST_ID_BASE = 910000L;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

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
    private GradeChangeLogRepository gradeChangeLogRepository;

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

    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> studentIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private long adminUserId;
    private long teacherId;
    private long courseId;

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e07", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e07", "Passw0rd");
        adminUserId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                loginUserInfo("admin_e07", "Passw0rd"), "$.data.userId"));

        teacherId = createTeacher("修改孙老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        courseId = createCourse("GM9101", teacherId, "2026-2027-1");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM grade_change_log WHERE grade_id NOT IN (SELECT id FROM grade)");
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_ADMIN_MODIFY'");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e07").ifPresent(accountRepository::delete);
    }

    @Test
    void adminModify_scoreChange_updatesGrade_andWritesChangeLog() throws Exception {
        Grade grade = insertGrade(910051L, 910051L, courseId, new BigDecimal("88.5"),
                new BigDecimal("3.85"), "已录入");
        LocalDateTime publishedAt = grade.getPublishedAt();

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":92,\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                                + "\",\"reason\":\"录入有误,经核实更正\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.gradeId").value(String.valueOf(grade.getId())))
                .andExpect(jsonPath("$.data.oldScore").value(88.5))
                .andExpect(jsonPath("$.data.newScore").value(92))
                .andExpect(jsonPath("$.data.gradePoint").value(4.00));

        Grade after = gradeRepository.findById(grade.getId()).orElseThrow();
        assertThat(after.getScore()).isEqualByComparingTo("92");
        assertThat(after.getStatus()).isEqualTo("已录入");
        // 92 → (92-50)/10 = 4.2 → 封顶 4.00
        assertThat(after.getGradePoint()).isEqualByComparingTo("4.00");
        assertThat(after.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(after.getRecordedAt()).isNotNull();

        // 留痕:前后值、原因、操作人完整
        List<GradeChangeLog> logs = gradeChangeLogRepository.findByGradeIdOrderByIdDesc(grade.getId());
        assertThat(logs).hasSize(1);
        GradeChangeLog log = logs.get(0);
        assertThat(log.getOldScore()).isEqualByComparingTo("88.5");
        assertThat(log.getNewScore()).isEqualByComparingTo("92");
        assertThat(log.getReason()).isEqualTo("录入有误,经核实更正");
        assertThat(log.getOperatorId()).isEqualTo(adminUserId);
        assertThat(log.getOperatedAt()).isNotNull();

        // 审计(@Audited)落库
        Long auditRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE_ADMIN_MODIFY'", Long.class);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);
    }

    @Test
    void adminModify_toAbsent_nullsScoreAndPoint() throws Exception {
        Grade grade = insertGrade(910052L, 910052L, courseId, new BigDecimal("66.0"),
                new BigDecimal("1.60"), "已录入");

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"缺考\",\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                                + "\",\"reason\":\"考场记录补录为缺考\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.oldScore").value(66.0))
                .andExpect(jsonPath("$.data.newScore").doesNotExist());

        Grade after = gradeRepository.findById(grade.getId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo("缺考");
        assertThat(after.getScore()).isNull();
        assertThat(after.getGradePoint()).isNull();
        assertThat(after.getPublishedAt()).isNotNull();

        List<GradeChangeLog> logs = gradeChangeLogRepository.findByGradeIdOrderByIdDesc(grade.getId());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getOldScore()).isEqualByComparingTo("66.0");
        assertThat(logs.get(0).getNewScore()).isNull();
    }

    @Test
    void adminModify_reasonTooShort_returns9000() throws Exception {
        Grade grade = insertGrade(910053L, 910053L, courseId, new BigDecimal("88.5"),
                new BigDecimal("3.85"), "已录入");

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":92,\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                                + "\",\"reason\":\"abc\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));

        // 不留痕、不修改
        assertThat(gradeChangeLogRepository.findByGradeIdOrderByIdDesc(grade.getId())).isEmpty();
        Grade after = gradeRepository.findById(grade.getId()).orElseThrow();
        assertThat(after.getScore()).isEqualByComparingTo("88.5");
    }

    @Test
    void adminModify_versionConflict_returns6004() throws Exception {
        Grade grade = insertGrade(910054L, 910054L, courseId, new BigDecimal("88.5"),
                new BigDecimal("3.85"), "已录入");

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":92,\"updatedAt\":\"2000-01-01 00:00:00\",\"reason\":\"版本冲突测试原因\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6004));

        assertThat(gradeChangeLogRepository.findByGradeIdOrderByIdDesc(grade.getId())).isEmpty();
    }

    @Test
    void adminModify_unpublished_returns6009() throws Exception {
        Grade grade = insertGrade(910055L, 910055L, courseId, null, null, "待录入", false);

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                                + "\",\"reason\":\"未发布成绩不允许管理员修改\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6009));
    }

    @Test
    void adminModify_outOfRange_returns6001_andNoLog() throws Exception {
        Grade grade = insertGrade(910056L, 910056L, courseId, new BigDecimal("88.5"),
                new BigDecimal("3.85"), "已录入");

        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":150,\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                                + "\",\"reason\":\"超范围成绩应当被拒绝\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6001));

        assertThat(gradeChangeLogRepository.findByGradeIdOrderByIdDesc(grade.getId())).isEmpty();
    }

    @Test
    void adminModify_notFound_returns6002() throws Exception {
        mockMvc.perform(patch("/api/grades/999999/admin-modify")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"score\":80,\"updatedAt\":\"2026-01-01 00:00:00\",\"reason\":\"记录不存在测试原因\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6002));
    }

    @Test
    void adminModify_roleGuards() throws Exception {
        Grade grade = insertGrade(910057L, 910057L, courseId, new BigDecimal("88.5"),
                new BigDecimal("3.85"), "已录入");
        String body = "{\"score\":90,\"updatedAt\":\"" + fmt(grade.getUpdatedAt())
                + "\",\"reason\":\"越权请求应当被拒绝\"}";

        // 教师:403
        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 学生建档后登录:403(学号自动生成,初始密码为学号后 6 位)
        String studentNo = createStudent("修改学生甲");
        MockHttpSession student = login(studentNo, studentNo.substring(studentNo.length() - 6));
        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 未登录:401
        mockMvc.perform(patch("/api/grades/" + grade.getId() + "/admin-modify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId,
                              BigDecimal score, BigDecimal gradePoint, String status) {
        return insertGrade(enrollmentId, studentId, courseId, score, gradePoint, status, true);
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId,
                              BigDecimal score, BigDecimal gradePoint, String status, boolean published) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
        grade.setScore(score);
        grade.setGradePoint(gradePoint);
        grade.setStatus(status);
        if (published) {
            grade.setPublishedAt(LocalDateTime.now());
        }
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(enrollmentId);
        return gradeRepository.findById(grade.getId()).orElseThrow();
    }

    private String fmt(LocalDateTime time) {
        return time.format(FORMATTER);
    }

    private String loginUserInfo(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getContentAsString();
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
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩修改课程\",\"credits\":3.0"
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
        studentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        usernames.add(generatedNo);
        return generatedNo;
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
