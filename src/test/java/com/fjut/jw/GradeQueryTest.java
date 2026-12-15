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
 * E-06 成绩查询自测:
 * 学生 /my 仅见已发布(未发布/待录入不可见)、学期过滤、绩点汇总(缺考不参与、平均=Σ绩点×学分÷Σ学分)、
 * 管理员 /grades 组合过滤(课程/学期/关键字/班级/状态)与审计落库、教师名单 keyword+分页、角色矩阵。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeQueryTest {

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
    private MockHttpSession student1Session;
    private MockHttpSession student2Session;
    private long teacherId;
    private long courseId1;
    private long courseId2;
    private long student1Id;
    private long student2Id;
    /** 自动生成的学号(setUp 回读,登录与关键字断言使用) */
    private String student1No;
    private String student2No;

    @BeforeEach
    void setUp() throws Exception {
        // 本类按学号/姓名/班级全量组合查询成绩表,先清扫可能遗留的孤儿 grade 行(成绩必须挂在选课上)
        jdbcTemplate.update(
                "DELETE g FROM grade g LEFT JOIN enrollment e ON g.enrollment_id = e.id WHERE e.id IS NULL");
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e06", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e06", "Passw0rd");

        teacherId = createTeacher("查询钱老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        courseId1 = createCourse("GQ9101", teacherId, "2026-2027-1");
        courseId2 = createCourse("GQ9102", teacherId, "2027-2028-1");

        student1Id = createStudent("查询甲");
        student2Id = createStudent("查询乙");
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与断言
        student1No = studentRepository.findById(student1Id).orElseThrow().getStudentNo();
        student2No = studentRepository.findById(student2Id).orElseThrow().getStudentNo();
        student1Session = login(student1No, student1No.substring(student1No.length() - 6));
        student2Session = login(student2No, student2No.substring(student2No.length() - 6));

        // s1:两门已发布已录入(参与绩点);s2:一门已发布缺考(不参与绩点)+一门未发布(不可见)
        insertGrade(910041L, student1Id, courseId1, new BigDecimal("88.5"), new BigDecimal("3.85"),
                "已录入", true);
        insertGrade(910042L, student1Id, courseId2, new BigDecimal("70"), new BigDecimal("2.00"),
                "已录入", true);
        insertGrade(910043L, student2Id, courseId1, null, null, "缺考", true);
        insertGrade(910044L, student2Id, courseId2, new BigDecimal("95"), new BigDecimal("4.00"),
                "已录入", false);

        // 名单契约(E-04):course1 的有效选课为两名学生
        when(enrollmentApi.listActiveStudents(eq(courseId1))).thenReturn(List.of(
                new EnrollmentStudentDto(910041L, student1Id, student1No, "查询甲", "网工2401"),
                new EnrollmentStudentDto(910043L, student2Id, student2No, "查询乙", "网工2401")));
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_ADMIN_QUERY'");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e06").ifPresent(accountRepository::delete);
    }

    @Test
    void my_publishedOnly_withSummaryMath() throws Exception {
        // s1 汇总:3.85×3.0 + 2.00×3.0 = 17.55;平均 = 17.55 ÷ 6.0 = 2.93
        mockMvc.perform(get("/api/grades/my").session(student1Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].courseNo").value("GQ9101"))
                .andExpect(jsonPath("$.data.items[0].score").value(88.5))
                .andExpect(jsonPath("$.data.items[0].gradePoint").value(3.85))
                .andExpect(jsonPath("$.data.summary.totalCredits").value(6.0))
                .andExpect(jsonPath("$.data.summary.weightedPoint").value(17.55))
                .andExpect(jsonPath("$.data.summary.averagePoint").value(2.93));
    }

    @Test
    void my_semesterFilter() throws Exception {
        mockMvc.perform(get("/api/grades/my")
                        .param("semester", "2027-2028-1")
                        .session(student1Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].courseNo").value("GQ9102"));
    }

    @Test
    void my_unpublishedInvisible_andAbsentExcludedFromSummary() throws Exception {
        // s2:仅缺考可见;95 分未发布不可见;缺考不参与汇总 → averagePoint 为 null
        mockMvc.perform(get("/api/grades/my").session(student2Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value("缺考"))
                .andExpect(jsonPath("$.data.items[0].score").doesNotExist())
                .andExpect(jsonPath("$.data.summary.totalCredits").value(0.0))
                .andExpect(jsonPath("$.data.summary.averagePoint").doesNotExist());
    }

    @Test
    void my_gpaOverview_matchesParticipatingCoursesOnly() throws Exception {
        // s1:两门参与(88.5→3.85×3.0 + 70→2.00×3.0) → 平均 2.93,学分合计 6.0,课程数 2
        mockMvc.perform(get("/api/grades/my/gpa").session(student1Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.averageGpa").value(2.93))
                .andExpect(jsonPath("$.data.totalCredits").value(6.0))
                .andExpect(jsonPath("$.data.courseCount").value(2));

        // s2:仅缺考已发布 → 无参与课程,averageGpa 为 null
        mockMvc.perform(get("/api/grades/my/gpa").session(student2Session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.averageGpa").doesNotExist())
                .andExpect(jsonPath("$.data.totalCredits").value(0.0))
                .andExpect(jsonPath("$.data.courseCount").value(0));
    }

    @Test
    void admin_queryFilters_andAuditWritten() throws Exception {
        // 全量 4 条
        mockMvc.perform(get("/api/grades").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(4));

        // 按课程
        mockMvc.perform(get("/api/grades").param("courseId", String.valueOf(courseId1))
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(2));

        // 按学期
        mockMvc.perform(get("/api/grades").param("semester", "2027-2028-1")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(2));

        // 按学号关键字
        mockMvc.perform(get("/api/grades").param("keyword", student1No)
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(2));

        // 按姓名关键字
        mockMvc.perform(get("/api/grades").param("keyword", "查询乙")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(2));

        // 按班级
        mockMvc.perform(get("/api/grades").param("className", "网工2401")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(4));

        // 按状态
        mockMvc.perform(get("/api/grades").param("status", "缺考")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value("缺考"));

        // 查询审计(@Audited)落库
        Long auditRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE_ADMIN_QUERY'", Long.class);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);
    }

    @Test
    void admin_pagination() throws Exception {
        mockMvc.perform(get("/api/grades")
                        .param("page", "1").param("size", "3")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.total").value(4))
                .andExpect(jsonPath("$.data.items.length()").value(3));
        mockMvc.perform(get("/api/grades")
                        .param("page", "2").param("size", "3")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void roster_keywordAndPagination() throws Exception {
        // 无关键字:名单 2 条
        mockMvc.perform(get("/api/grades/course/" + courseId1).session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        // 学号关键字
        mockMvc.perform(get("/api/grades/course/" + courseId1)
                        .param("keyword", student1No)
                        .session(teacherSession))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].studentNo").value(student1No));

        // 姓名关键字
        mockMvc.perform(get("/api/grades/course/" + courseId1)
                        .param("keyword", "查询乙")
                        .session(teacherSession))
                .andExpect(jsonPath("$.data.total").value(1));

        // 分页
        mockMvc.perform(get("/api/grades/course/" + courseId1)
                        .param("page", "1").param("size", "1")
                        .session(teacherSession))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void query_roleGuards() throws Exception {
        // 管理员组合查询:仅 ADMIN
        mockMvc.perform(get("/api/grades").session(teacherSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/grades").session(student1Session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/grades").with(csrf().asHeader()))
                .andExpect(status().isUnauthorized());

        // 学生本人成绩:仅 STUDENT
        mockMvc.perform(get("/api/grades/my").session(teacherSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/grades/my").session(adminSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/grades/my").with(csrf().asHeader()))
                .andExpect(status().isUnauthorized());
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
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩查询课程\",\"credits\":3.0"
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

    private long createStudent(String name) throws Exception {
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
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        usernames.add(generatedNo);
        return id;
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
