package com.fjut.jw;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentSucceededEvent;
import com.fjut.jw.enrollment.internal.domain.EnrollmentEventStatus;
import com.fjut.jw.enrollment.internal.application.EnrollmentEventService;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.model.EnrollmentEvent;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.internal.security.SecurityConfig;
import com.fjut.jw.shared.internal.repository.AuditLogRepository;
import com.fjut.jw.shared.ports.GradeStatusPort;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-06 事件持久化与重试自测:选课同事务写事件行并在提交后发布、
 * 扫描器补投待处理行、投递失败按退避标记失败、对账为查无成绩记录的有效选课补发事件。
 */
@SpringBootTest
@AutoConfigureMockMvc
@RecordApplicationEvents
class EnrollmentEventTest {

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

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GradeStatusPort gradeStatusPort;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private static final List<String> TEST_COURSE_NOS = List.of("CS930");

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        jdbcTemplate.update(
                "DELETE g FROM grade g LEFT JOIN enrollment e ON g.enrollment_id = e.id WHERE e.id IS NULL");
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdEnrollmentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        createAccount("admin_d06", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_d06", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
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
        accountRepository.findByUsername("admin_d06").ifPresent(accountRepository::delete);
    }

    @Test
    void enroll_persistsEventAndPublishesAfterCommit(ApplicationEvents events) throws Exception {
        long teacherId = createTeacher("事件王老师");
        long courseId = createOpenCourse("CS930", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("事件甲");
        Long enrollmentId = enroll(student, courseId);

        // 选课事务提交后:事件行存在且已投递成功
        List<EnrollmentEvent> rows = eventRepository.findAll().stream()
                .filter(e -> e.getPayload().contains("\"enrollmentId\":" + enrollmentId))
                .toList();
        assertThat(rows).hasSize(1);
        EnrollmentEvent row = rows.get(0);
        assertThat(row.getEventType()).isEqualTo("ENROLLMENT_SUCCEEDED");
        assertThat(row.getStatus()).isEqualTo(EnrollmentEventStatus.SUCCESS.label());
        assertThat(row.getProcessedAt()).isNotNull();
        Map<?, ?> payload = objectMapper.readValue(row.getPayload(), Map.class);
        assertThat(((Number) payload.get("enrollmentId")).longValue()).isEqualTo(enrollmentId);
        assertThat(((Number) payload.get("courseId")).longValue()).isEqualTo(courseId);
        assertThat(((Number) payload.get("studentId")).longValue())
                .isEqualTo(createdStudentIds.get(createdStudentIds.size() - 1).longValue());

        // 事务提交后发布了选课成功事件(供 E-03 监听)
        assertThat(events.stream(EnrollmentSucceededEvent.class).count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void publishPending_republishesPendingRows() throws Exception {
        long teacherId = createTeacher("事件李老师");
        long courseId = createOpenCourse("CS930", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("事件乙");
        enroll(student, courseId);

        // 模拟"提交后崩溃"漏投:事件行停留在待处理
        EnrollmentEvent row = eventRepository.findAll().get(0);
        row.setStatus(EnrollmentEventStatus.PENDING.label());
        row.setProcessedAt(null);
        eventRepository.save(row);

        // 扫描器补投:待处理行被再次发布并标记成功
        eventService().publishPending();

        EnrollmentEvent republished = eventRepository.findById(row.getId()).orElseThrow();
        assertThat(republished.getStatus()).isEqualTo(EnrollmentEventStatus.SUCCESS.label());
        assertThat(republished.getProcessedAt()).isNotNull();
    }

    @Test
    void deliverFailure_marksFailedWithBackoff() {
        EnrollmentEvent row = new EnrollmentEvent();
        row.setEventType("ENROLLMENT_SUCCEEDED");
        row.setPayload("{\"studentId\":999901,\"courseId\":999902,\"enrollmentId\":999903}");
        row = eventRepository.save(row);

        // 构造投递必失败的实例(publisher 抛异常),验证失败标记与退避排期
        EnrollmentEventService failing = new EnrollmentEventService(
                eventRepository,
                event -> { throw new IllegalStateException("下游不可用"); },
                gradeStatusPort,
                objectMapper,
                new com.fjut.jw.enrollment.internal.application.EnrollmentEventPersister(eventRepository));

        failing.deliver(row.getId(), row.getId(), 999903L, 999901L, 999902L, LocalDateTime.now());
        EnrollmentEvent failed = eventRepository.findById(row.getId()).orElseThrow();
        assertThat(failed.getStatus()).isEqualTo(EnrollmentEventStatus.FAILED.label());
        assertThat(failed.getRetryCount()).isEqualTo(1);
        assertThat(failed.getLastError()).contains("下游不可用");
        assertThat(failed.getNextRetryAt()).isAfter(LocalDateTime.now().plusSeconds(30));

        // 第二次失败:退避加大(1→5 分钟)
        failing.deliver(row.getId(), row.getId(), 999903L, 999901L, 999902L, LocalDateTime.now());
        EnrollmentEvent failedAgain = eventRepository.findById(row.getId()).orElseThrow();
        assertThat(failedAgain.getRetryCount()).isEqualTo(2);
        assertThat(failedAgain.getNextRetryAt()).isAfter(LocalDateTime.now().plusMinutes(4));
    }

    @Test
    void reconcile_backfillsActiveEnrollmentWithoutGrade() throws Exception {
        long teacherId = createTeacher("事件张老师");
        long courseId = createOpenCourse("CS930", 60, teacherId);
        MockHttpSession student = createAndLoginStudent("事件丙");
        enroll(student, courseId);

        // LE-01 集成修复(监听器 REQUIRES_NEW)后,真实链路会在选课后同步创建待录入成绩;
        // 本用例需模拟"成绩记录缺失"场景,显式删除该成绩行,使对账条件(GradeStatusPort 返回 null)成立
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id = ?",
                createdEnrollmentIds.get(createdEnrollmentIds.size() - 1));

        int rowsBefore = eventRepository.findAll().size();

        // 成绩记录缺失(GradeStatusPort 返回 null):对账补发一条事件
        eventService().reconcile();

        assertThat(eventRepository.findAll().size()).isGreaterThan(rowsBefore);

        // 补录成绩后:对账不再补发
        Long enrollmentId = createdEnrollmentIds.get(createdEnrollmentIds.size() - 1);
        Long studentId = createdStudentIds.get(createdStudentIds.size() - 1);
        jdbcTemplate.update(
                "INSERT INTO grade(enrollment_id, student_id, course_id, status) VALUES (?, ?, ?, '待录入')",
                enrollmentId, studentId, courseId);
        int rowsWithGrade = eventRepository.findAll().size();
        eventService().reconcile();
        assertThat(eventRepository.findAll().size()).isEqualTo(rowsWithGrade);
    }

    private EnrollmentEventService eventService() {
        // 直接构造被测服务,便于显式触发扫描/对账(不由调度器触发);Persister 手工构造(测试中无事务要求)
        return new EnrollmentEventService(eventRepository,
                event -> { /* 测试中无真实监听者 */ },
                gradeStatusPort,
                objectMapper,
                new com.fjut.jw.enrollment.internal.application.EnrollmentEventPersister(eventRepository));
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
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"事件校验课程\",\"credits\":3.0"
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
