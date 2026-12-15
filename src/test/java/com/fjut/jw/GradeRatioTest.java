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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-11 成绩比例设置自测:
 * 教师录入期开始前设比例成功/录入期已开始 6008/非本人课程 403;
 * 管理员设全部课程(不受录入期窗口限制)/设默认模板;合计≠100 6013;权重越界 9000;实验权重 0 可配;
 * 课程未配置比例时 DEFAULT 模板兜底(fromDefault=true);发布联动 locked=1 后修改 6010;角色矩阵。
 * 学期 2026-2027-1 录入期已开始(教师窗口关闭),学期 2099-2100-1 录入期未开始(教师窗口开放)。
 * properties 与 GradePublishTest 完全一致:复用同一 Spring 上下文,避免新增上下文×连接池压爆 MySQL 连接数。
 */
@SpringBootTest(properties = {
        "jw.grade.entry-periods.[2026-2027-1].start=2026-01-01 00:00:00",
        "jw.grade.entry-periods.[2026-2027-1].end=2099-01-01 00:00:00",
        "jw.grade.entry-periods.[2099-2100-1].start=2099-01-01 00:00:00",
        "jw.grade.entry-periods.[2099-2100-1].end=2099-12-31 23:59:59"
})
@AutoConfigureMockMvc
class GradeRatioTest {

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
    private final List<String> touchedRatioCourseNos = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private long teacherId;
    private long activePeriodCourseId;
    private long futurePeriodCourseId;

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();
        touchedRatioCourseNos.clear();

        createAccount("admin_e11", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e11", "Passw0rd");

        teacherId = createTeacher("比例王老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        activePeriodCourseId = createCourse("GR9001", teacherId, "2026-2027-1");
        futurePeriodCourseId = createCourse("GR9002", teacherId, "2099-2100-1");
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_RATIO_SET'");
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_PUBLISH'");
        // 测试课程比例行清理;DEFAULT 哨兵行保留并恢复 V7006 初始值
        for (String courseNo : touchedRatioCourseNos) {
            jdbcTemplate.update("DELETE FROM grade_ratio WHERE course_id = ?", courseNo);
        }
        jdbcTemplate.update("UPDATE grade_ratio SET homework_weight = 20.00, routine_weight = 10.00,"
                + " experiment_weight = 20.00, final_weight = 50.00, locked = 0 WHERE course_id = 'DEFAULT'");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    @Test
    void teacher_setRatio_beforeEntryPeriod_success() throws Exception {
        mockMvc.perform(put("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseNo").value("GR9002"))
                .andExpect(jsonPath("$.data.homeworkWeight").value(20.00))
                .andExpect(jsonPath("$.data.locked").value(false))
                .andExpect(jsonPath("$.data.fromDefault").value(false));

        mockMvc.perform(get("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.experimentWeight").value(20.00))
                .andExpect(jsonPath("$.data.fromDefault").value(false));
    }

    @Test
    void teacher_setRatio_entryPeriodStarted_returns6008() throws Exception {
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6008));
    }

    @Test
    void teacher_setRatio_notOwner_returns403() throws Exception {
        long otherTeacherId = createTeacher("比例李老师");
        String otherNo = teacherRepository.findById(otherTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession otherTeacher = login(otherNo, otherNo.substring(Math.max(0, otherNo.length() - 6)));

        mockMvc.perform(put("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .session(otherTeacher)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());
    }

    @Test
    void admin_setRatio_anyCourse_bypassEntryPeriod() throws Exception {
        // 管理员可设全部课程,不受教师录入期窗口限制
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("25.00", "15.00", "10.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseNo").value("GR9001"))
                .andExpect(jsonPath("$.data.routineWeight").value(15.00));
    }

    @Test
    void setRatio_sumNot100_returns6013() throws Exception {
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("19.99", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6013))
                .andExpect(jsonPath("$.message").value("比例合计不等于 100(当前 99.99)"));
    }

    @Test
    void setRatio_weightOutOfRange_returns9000() throws Exception {
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("-5.00", "10.00", "20.00", "75.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000))
                .andExpect(jsonPath("$.message").value("作业权重必须在 0~100 之间"));
    }

    @Test
    void setRatio_experimentWeightZero_allowed() throws Exception {
        // 无实验环节课程:实验权重 0 可配,合计仍须等于 100
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "20.00", "0", "60.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.experimentWeight").value(0));
    }

    @Test
    void defaultTemplate_adminSet_andCourseFallback() throws Exception {
        // 管理员设置默认模板
        mockMvc.perform(put("/api/grade-ratios/default")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("15.00", "15.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseNo").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.homeworkWeight").value(15.00));

        // 未配置课程级比例的课程:兜底自 DEFAULT(fromDefault=true)
        mockMvc.perform(get("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.fromDefault").value(true))
                .andExpect(jsonPath("$.data.experimentWeight").value(20.00));
    }

    @Test
    void setRatio_afterPublish_returns6010_withLockedFlag() throws Exception {
        // 管理员先设比例(录入期窗口不影响管理员) → 教师录入并发布 → locked=1 → 再改 6010
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        Grade grade = insertGrade(910041L, 910031L, activePeriodCourseId, new BigDecimal("88.5"), "已录入");
        when(enrollmentApi.listActiveStudents(eq(activePeriodCourseId))).thenReturn(List.of(
                new EnrollmentStudentDto(910041L, 910031L, "3248940011", "比例学生甲", "网工2401")));

        mockMvc.perform(post("/api/grades/course/" + activePeriodCourseId + "/publish")
                        .session(teacherSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 发布联动:locked=1 落库
        Long locked = jdbcTemplate.queryForObject(
                "SELECT locked FROM grade_ratio WHERE course_id = 'GR9001'", Long.class);
        assertThat(locked).isEqualTo(1);

        // 发布后再改:6010(锁定判定 + 已发布成绩兜底判定)
        mockMvc.perform(put("/api/grade-ratios/course/" + activePeriodCourseId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("30.00", "10.00", "20.00", "40.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6010))
                .andExpect(jsonPath("$.message").value("课程 GR9001 成绩已发布,比例已锁定,设置需走成绩提交返回申请"));
    }

    @Test
    void roleAndAuthGuard() throws Exception {
        // 学生:403
        MockHttpSession student = createAndLoginStudent("比例学生乙");
        mockMvc.perform(put("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 教师设默认模板:403(仅管理员)
        mockMvc.perform(put("/api/grade-ratios/default")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("15.00", "15.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 未登录:401
        mockMvc.perform(put("/api/grade-ratios/course/" + futurePeriodCourseId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(weights("20.00", "10.00", "20.00", "50.00"))
                        .with(csrf().asHeader()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    private String weights(String homework, String routine, String experiment, String finalScore) {
        return "{\"homeworkWeight\":" + homework + ",\"routineWeight\":" + routine
                + ",\"experimentWeight\":" + experiment + ",\"finalWeight\":" + finalScore + "}";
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
        return grade;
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
        touchedRatioCourseNos.add(courseNo);
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"比例课程\",\"credits\":3.0"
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
