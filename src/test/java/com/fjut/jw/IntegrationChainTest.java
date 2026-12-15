package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.internal.domain.EnrollmentEventStatus;
import com.fjut.jw.enrollment.internal.model.EnrollmentEvent;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.repository.StudentRepository;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import com.jayway.jsonpath.JsonPath;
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
 * LE-01 全链路集成测试(角色 E 牵头,五主机协作收官节点):
 * 不 Mock EnrollmentApi,贯通 A 账户/B 学籍教师/C 课程/D 选课与事件/E 成绩五个模块的真实 Bean 链路——
 * 管理员建教师/课程/学生 → 学生选课(D-06 真实事件发布,afterCommit 投递)→ 成绩初始化待录入(E-03 真实消费)→
 * 教师批量录入(绩点换算)→ 发布(录入期 fail-closed + 名单完整性)→ 学生查询本人成绩与绩点(仅已发布)→
 * 退课被 GradeStatusPort 拦截(5006,fail-closed)→ 待录入阶段可退课且重选复用原记录。
 * 录入期按学期全局配置为当前处于期内(经管理员确认口径,未配置一律拒绝发布)。
 */
@SpringBootTest(properties = {
        "jw.grade.entry-periods.[2026-2027-1].start=2026-01-01 00:00:00",
        "jw.grade.entry-periods.[2026-2027-1].end=2099-01-01 00:00:00"
})
@AutoConfigureMockMvc
class IntegrationChainTest {

    private static final String ADMIN_USERNAME = "admin_le01";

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

    private final List<Long> enrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> studentIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> studentNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    private MockHttpSession adminSession;
    /** createAndLoginStudent 最近一次自动生成的学号(教师名单断言使用) */
    private String studentNo;

    @BeforeEach
    void setUp() throws Exception {
        enrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        studentNos.clear();
        usernames.clear();
        createAccount(ADMIN_USERNAME, "Passw0rd", Role.ADMIN);
        adminSession = login(ADMIN_USERNAME, "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        // 成绩行按本用例的选课 ID 清理,再清选课与事件行,最后清被引用的主数据(表间无数据库外键)
        enrollmentIds.forEach(id ->
                jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id = ?", id));
        enrollmentRepository.deleteAll();
        eventRepository.deleteAll();
        jdbcTemplate.update(
                "DELETE FROM audit_log WHERE action IN ('GRADE_PUBLISH','GRADE_ADMIN_MODIFY','GRADE_EXPORT')");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        studentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(studentRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername(ADMIN_USERNAME).ifPresent(accountRepository::delete);
    }

    @Test
    void fullChain_enroll_init_entry_publish_query_dropLocked() throws Exception {
        long teacherId = createTeacher("链路王老师");
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        long courseId = createOpenCourse("LE9001", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("链路甲");

        // (1) 学生选课:真实选课事务,扣减名额并同事务写事件行
        MvcResult enrollResult = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("已选"))
                .andExpect(jsonPath("$.data.remaining").value(59))
                .andReturn();
        Long enrollmentId = Long.parseLong(JsonPath.read(
                enrollResult.getResponse().getContentAsString(), "$.data.enrollmentId"));
        enrollmentIds.add(enrollmentId);

        // (2) 成绩初始化:D-06 事件在事务提交后同步投递,E-03 真实监听器幂等建"待录入"成绩;
        //     事件行簿记为成功,教师名单可查到该学生且带 gradeId(整条 D→E 链路经真实 Bean 贯通)
        MvcResult roster = mockMvc.perform(get("/api/grades/course/" + courseId).session(teacherSession(teacherNo)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].enrollmentId").value(String.valueOf(enrollmentId)))
                .andExpect(jsonPath("$.data.items[0].studentNo").value(studentNo))
                .andExpect(jsonPath("$.data.items[0].status").value("待录入"))
                .andExpect(jsonPath("$.data.items[0].published").value(false))
                .andReturn();
        String gradeId = JsonPath.read(roster.getResponse().getContentAsString(), "$.data.items[0].gradeId");
        String updatedAt = JsonPath.read(roster.getResponse().getContentAsString(), "$.data.items[0].updatedAt");
        assertThat(gradeId).isNotBlank();

        List<EnrollmentEvent> eventRows = eventRepository.findAll().stream()
                .filter(e -> e.getPayload().contains("\"enrollmentId\":" + enrollmentId))
                .toList();
        assertThat(eventRows).hasSize(1);
        assertThat(eventRows.get(0).getStatus()).isEqualTo(EnrollmentEventStatus.SUCCESS.label());
        assertThat(eventRows.get(0).getProcessedAt()).isNotNull();

        Grade pending = gradeRepository.findByEnrollmentId(enrollmentId).orElseThrow();
        assertThat(pending.getId()).isEqualTo(Long.parseLong(gradeId));
        assertThat(pending.getStatus()).isEqualTo("待录入");
        assertThat(pending.getScore()).isNull();

        // (3) 教师批量录入:88.5 → 绩点 (88.5-50)/10 = 3.85,留痕录入人与时间
        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession(teacherNo))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + gradeId
                                + "\",\"score\":88.5,\"updatedAt\":\"" + updatedAt + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].status").value("已录入"));

        Grade entered = gradeRepository.findByEnrollmentId(enrollmentId).orElseThrow();
        assertThat(entered.getScore()).isEqualByComparingTo("88.5");
        assertThat(entered.getGradePoint()).isEqualByComparingTo("3.85");
        assertThat(entered.getRecordedBy()).isEqualTo(teacherId);
        assertThat(entered.getRecordedAt()).isNotNull();
        assertThat(entered.getPublishedAt()).isNull();

        // (4) 发布:录入期校验通过 + 名单完整性通过,published_at 写入且状态保留原值,审计落库
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherSession(teacherNo))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items[0].published").value(true))
                .andExpect(jsonPath("$.data.items[0].status").value("已录入"));

        Grade published = gradeRepository.findByEnrollmentId(enrollmentId).orElseThrow();
        assertThat(published.getPublishedAt()).isNotNull();
        assertThat(published.getStatus()).isEqualTo("已录入");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE_PUBLISH'", Long.class))
                .isGreaterThanOrEqualTo(1);

        // (5) 学生查询本人成绩与绩点:仅已发布可见,绩点 = Σ(绩点×学分) ÷ Σ学分 = 3.85
        MvcResult myGrades = mockMvc.perform(get("/api/grades/my").session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].courseNo").value("LE9001"))
                .andExpect(jsonPath("$.data.items[0].status").value("已录入"))
                .andReturn();
        assertThat(new BigDecimal(JsonPath.read(
                myGrades.getResponse().getContentAsString(), "$.data.summary.totalCredits").toString()))
                .isEqualByComparingTo("3.0");
        assertThat(new BigDecimal(JsonPath.read(
                myGrades.getResponse().getContentAsString(), "$.data.summary.averagePoint").toString()))
                .isEqualByComparingTo("3.85");

        MvcResult gpa = mockMvc.perform(get("/api/grades/my/gpa").session(student))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseCount").value(1))
                .andReturn();
        assertThat(new BigDecimal(JsonPath.read(
                gpa.getResponse().getContentAsString(), "$.data.averageGpa").toString()))
                .isEqualByComparingTo("3.85");
        assertThat(new BigDecimal(JsonPath.read(
                gpa.getResponse().getContentAsString(), "$.data.totalCredits").toString()))
                .isEqualByComparingTo("3.0");

        // (6) 退课拦截:成绩已录入且已发布,GradeStatusPort fail-closed 返回 5006,选课记录保持"已选"
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5006));

        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus()).isEqualTo("已选");
        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isEqualTo(1);
    }

    @Test
    void drop_allowedWhilePendingEntry_thenReenrollReusesRow() throws Exception {
        long teacherId = createTeacher("链路李老师");
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        long courseId = createOpenCourse("LE9002", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("链路乙");

        // 选课 → 待录入成绩已初始化
        MvcResult enrollResult = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        Long enrollmentId = Long.parseLong(JsonPath.read(
                enrollResult.getResponse().getContentAsString(), "$.data.enrollmentId"));
        enrollmentIds.add(enrollmentId);
        assertThat(gradeRepository.findByEnrollmentId(enrollmentId).orElseThrow().getStatus())
                .isEqualTo("待录入");

        // 待录入阶段退课放行:记录置"已退"、释放名额;成绩行保留不删(唯一键随选课行复用)
        mockMvc.perform(post("/api/enrollments/" + enrollmentId + "/drop")
                        .session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.enrollmentId").value(String.valueOf(enrollmentId)))
                .andExpect(jsonPath("$.data.released").value(true))
                .andExpect(jsonPath("$.data.remaining").value(60));

        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus()).isEqualTo("已退");
        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isZero();
        assertThat(gradeRepository.findByEnrollmentId(enrollmentId)).isPresent();

        // 重选复用原选课行,不新增;事件重复投递被监听器幂等跳过,成绩行仍只有一条且为待录入
        MvcResult reEnroll = mockMvc.perform(post("/api/enrollments")
                        .session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        Long reusedId = Long.parseLong(JsonPath.read(
                reEnroll.getResponse().getContentAsString(), "$.data.enrollmentId"));

        assertThat(reusedId).isEqualTo(enrollmentId);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus()).isEqualTo("已选");
        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isEqualTo(1);
        assertThat(gradeRepository.findByEnrollmentId(enrollmentId).orElseThrow().getStatus())
                .isEqualTo("待录入");

        // 教师名单仍只显示该学生一条,带原 gradeId
        mockMvc.perform(get("/api/grades/course/" + courseId).session(teacherSession(teacherNo)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].enrollmentId").value(String.valueOf(enrollmentId)));
    }

    private MockHttpSession teacherSession(String teacherNo) throws Exception {
        return login(teacherNo, teacherNo.substring(teacherNo.length() - 6));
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
        long id = Long.parseLong(JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        teacherNos.add(generatedNo);
        usernames.add(generatedNo);
        return id;
    }

    private long createOpenCourse(String courseNo, int capacity, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"集成链路课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
                                + ",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        courseIds.add(id);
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
        long id = Long.parseLong(JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        studentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        studentNos.add(generatedNo);
        usernames.add(generatedNo);
        studentNo = generatedNo;
        // 关联账户初始密码为学号后 6 位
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
