package com.fjut.jw;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.VenueBooking;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.course.internal.application.ScheduleService;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeChangeLogRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-11 审核流与副作用联调自测:POST /api/applications/{appId}/review(仅管理员)。
 * 通过 → 副作用同事务立即执行:X 经 CoursePort 建 K 规则课程草稿;T 变更排课/纯停课删除排课行;
 * Y 写 venue_booking 占用账本(相交占用终检失败 7005 且申请保持待审核);C 置账本 CANCELLED;
 * R 经 GradePort 回退已发布成绩并留痕;M 经 ProfilePort 白名单更新档案(黑名单字段 7005 回滚)。
 * 驳回原因必填且不产生副作用;终态再审核 7003;非法动作 9000;申请不存在 7007。
 * 教师经 REST 建档(自动账户,密码=工号);学期主数据与节次配置、排课行均用测试隔离段。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApplicationReviewTest {

    private static final String SEMESTER_D = "2098-2097-9";
    private static final long TEST_ID_BASE = 931000L;
    /** 测试学生(2026-12-12 拍板扩展:学生 Y/C/M 申请链路) */
    private static final long STUDENT_ID = 931998L;
    /** 直插学生学号:新格式 S+学院01+专业0103+入学年份2099+流水902(流水为本类专用,避免跨类冲突) */
    private static final String STUDENT_NO = "S0101032099902";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private VenueBookingRepository venueBookingRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private GradeRepository gradeRepository;

    @Autowired
    private GradeChangeLogRepository gradeChangeLogRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private MajorApi majorApi;

    /** 01 学院首个专业(工号自动生成归属,MajorDto.id 为字符串契约) */
    private String csMajorId;

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private MockHttpSession studentSession;
    private String csCollegeId;
    private long teacherId;
    /** 自动生成的教师工号(登录/申请归属/清理用) */
    private String teacherNo;

    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> scheduleIds = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        gradeEnrollmentIds.clear();
        courseIds.clear();
        scheduleIds.clear();
        usernames.clear();

        // 学期主数据与节次配置(测试隔离学期,排课校验 4012 前置)
        jdbcTemplate.update("DELETE FROM semester_config WHERE semester_code = ?", SEMESTER_D);
        semesterRepository.findBySemesterCode(SEMESTER_D).ifPresent(semesterRepository::delete);
        Semester semester = new Semester();
        semester.setSemesterCode(SEMESTER_D);
        semester.setName(SEMESTER_D + " D11测试学期");
        semester.setStartDate(LocalDate.of(2098, 9, 1));
        semester.setEndDate(LocalDate.of(2099, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setBreakWeeks("10,11");
        semester.setCurrent(false);
        semesterRepository.save(semester);

        createAccount("admin_d11", Role.ADMIN);
        adminSession = login("admin_d11", "Passw0rd");

        // 学生账户与学籍(2026-12-12 拍板扩展:学生可发起 Y/C/M)
        jdbcTemplate.update("DELETE FROM student WHERE id = ?", STUDENT_ID);
        jdbcTemplate.update(
                "INSERT INTO student (id, student_no, name, gender, class_name, major, grade_year, status, enroll_date)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                STUDENT_ID, STUDENT_NO, "D11学生", "男", "计算机2401", "计算机科学与技术",
                2025, "在读", LocalDate.of(2025, 9, 1));
        jdbcTemplate.update("DELETE FROM user_account WHERE username = 'student_d11'");
        jdbcTemplate.update(
                "INSERT INTO user_account (username, password_hash, role, ref_id, status)"
                        + " VALUES (?, ?, 'STUDENT', ?, 1)",
                "student_d11", passwordEncoder.encode("Passw0rd"), STUDENT_ID);
        studentSession = login("student_d11", "Passw0rd");

        // 节次配置(默认 10 节,管理员端点)
        mockMvc.perform(post("/api/semester-configs")
                        .session(adminSession)
                        .content("{\"semesterCode\":\"" + SEMESTER_D + "\"}")
                        .contentType(MediaType.APPLICATION_JSON)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());

        csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();

        // 教师建档(自动账户,密码=工号),教师登录提交申请(不传工号,后端自动生成)
        if (csMajorId == null) {
            csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        }
        MvcResult created = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"D11申请教师\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajorId + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        teacherId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                created.getResponse().getContentAsString(), "$.data.id"));
        // 回读自动生成工号(登录与清理用)
        teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        usernames.add(teacherNo);
        teacherSession = login(teacherNo, teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
    }

    @AfterEach
    void tearDown() {
        // 先排课与留痕,后课程与成绩,再申请三表与主数据
        scheduleIds.forEach(id -> jdbcTemplate.update("DELETE FROM course_schedule WHERE id = ?", id));
        jdbcTemplate.update("DELETE FROM grade_change_log WHERE grade_id IN (SELECT id FROM grade WHERE enrollment_id >= ?)",
                TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        courseIds.forEach(courseRepository::deleteById);
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM semester_config WHERE semester_code = ?", SEMESTER_D);
        semesterRepository.findBySemesterCode(SEMESTER_D).ifPresent(semesterRepository::delete);
        teacherRepository.findAll().stream()
                .filter(t -> teacherNo.equals(t.getTeacherNo()))
                .forEach(teacherRepository::delete);
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_d11").ifPresent(accountRepository::delete);
        accountRepository.findByUsername("student_d11").ifPresent(accountRepository::delete);
        jdbcTemplate.update("DELETE FROM student WHERE id = ?", STUDENT_ID);
    }

    @Test
    void approveNewCourseCreatesDraftWithKNo() throws Exception {
        long before = courseRepository.count();
        String appId = submitAndExtract("X", "{\"courseName\":\"软件测试新技术\",\"natureCode\":\"任选\","
                + "\"hours\":32,\"credits\":2,\"capacity\":50,\"majors\":[\"0101\"],\"semester\":\"" + SEMESTER_D + "\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviewerId").value("admin_d11"));

        // 副作用:K 规则建课草稿(K+学院号01+任选X+流水),教学班号含测试学期
        var course = courseRepository.findAll().stream()
                .filter(c -> c.getCourseNo().startsWith("K01X"))
                .filter(c -> SEMESTER_D.equals(c.getSemester()))
                .findFirst().orElseThrow();
        courseIds.add(course.getId());
        assertThat(course.getName()).isEqualTo("软件测试新技术");
        assertThat(course.getTeachingClassNo()).contains(SEMESTER_D).contains("0101");
        assertThat(course.getTeacherId()).isEqualTo(teacherId);
        assertThat(courseRepository.count()).isEqualTo(before + 1);
    }

    @Test
    void approveRescheduleUpdatesSlot() throws Exception {
        long courseId = createCourse("GE9302");
        String scheduleId = scheduleService.create(new ScheduleCreateRequest(
                courseId, 1, 1, 2, "1-16", "GJ01-101"));
        scheduleIds.add(Long.parseLong(scheduleId));

        String appId = submitAndExtract("T", "{\"teachingClassId\":" + courseId + ","
                + "\"original\":{\"scheduleId\":" + scheduleId + ",\"weekday\":1,\"startPeriod\":1,\"weeks\":\"1-16\"},"
                + "\"replacement\":{\"weekday\":3,\"startPeriod\":3,\"endPeriod\":4,"
                + "\"weeks\":\"1-16\",\"venueId\":\"GJ01-101\"},\"reason\":\"教研会议冲突调课\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        Integer day = jdbcTemplate.queryForObject(
                "SELECT day_of_week FROM course_schedule WHERE id = ?", Integer.class, Long.parseLong(scheduleId));
        Integer start = jdbcTemplate.queryForObject(
                "SELECT section_start FROM course_schedule WHERE id = ?", Integer.class, Long.parseLong(scheduleId));
        assertThat(day).isEqualTo(3);
        assertThat(start).isEqualTo(3);
    }

    @Test
    void approvePureStopDeletesSchedule() throws Exception {
        long courseId = createCourse("GE9303");
        String scheduleId = scheduleService.create(new ScheduleCreateRequest(
                courseId, 2, 3, 4, "1-16", "GJ01-101"));
        scheduleIds.add(Long.parseLong(scheduleId));

        String appId = submitAndExtract("T", "{\"teachingClassId\":" + courseId + ","
                + "\"original\":{\"scheduleId\":" + scheduleId + ",\"weekday\":2,\"startPeriod\":3,\"weeks\":\"1-16\"},"
                + "\"replacement\":null,\"reason\":\"公出停课一周\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));

        Integer remaining = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM course_schedule WHERE id = ?", Integer.class, Long.parseLong(scheduleId));
        assertThat(remaining).isZero();
        scheduleIds.remove(Long.parseLong(scheduleId));
    }

    @Test
    void approveVenueBookingWritesLedger() throws Exception {
        String appId = submitAndExtract("Y", "{\"venueId\":\"GJ01-101\",\"bookDate\":\"2099-01-05\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"学科竞赛集训占用\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        VenueBooking booking = venueBookingRepository.findByAppId(appId).orElseThrow();
        assertThat(booking.getStatus()).isEqualTo("ACTIVE");
        assertThat(booking.getVenueId()).isEqualTo("GJ01-101");
        assertThat(booking.getBookDate()).isEqualTo(LocalDate.of(2099, 1, 5));
    }

    @Test
    void venueBookingConflictKeepsPendingWith7005() throws Exception {
        // 造一笔相交的 ACTIVE 占用(2099-01-06, 2~3 节),Y 申请 1~2 节与之相交
        Application source = applicationRepository.save(pendingApplication("Y",
                "{\"venueId\":\"GJ01-101\",\"bookDate\":\"2099-01-06\",\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"既有\"}"));
        VenueBooking existing = new VenueBooking();
        existing.setAppId(source.getAppId());
        existing.setVenueId("GJ01-101");
        existing.setBookDate(LocalDate.of(2099, 1, 6));
        existing.setStartPeriod(2);
        existing.setEndPeriod(3);
        venueBookingRepository.save(existing);

        String appId = submitAndExtract("Y", "{\"venueId\":\"GJ01-101\",\"bookDate\":\"2099-01-06\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"冲突预约终检\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(7005));

        // 副作用失败整体回滚:申请保持待审核,账本无本申请记录
        assertThat(applicationRepository.findById(appId).orElseThrow().getStatus()).isEqualTo("PENDING");
        assertThat(venueBookingRepository.findByAppId(appId)).isEmpty();
        assertThat(venueBookingRepository.findByAppId(source.getAppId())).isPresent();
    }

    @Test
    void approveVenueCancelCancelsBooking() throws Exception {
        Application source = applicationRepository.save(pendingApplication("Y",
                "{\"venueId\":\"GJ01-101\",\"bookDate\":\"2099-01-07\",\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"既有\"}"));
        VenueBooking booking = new VenueBooking();
        booking.setAppId(source.getAppId());
        booking.setVenueId("GJ01-101");
        booking.setBookDate(LocalDate.of(2099, 1, 7));
        booking.setStartPeriod(1);
        booking.setEndPeriod(2);
        VenueBooking saved = venueBookingRepository.save(booking);

        String appId = submitAndExtract("C", "{\"bookingId\":" + saved.getBookingId() + "}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));

        assertThat(venueBookingRepository.findById(saved.getBookingId()).orElseThrow().getStatus())
                .isEqualTo("CANCELLED");
    }

    @Test
    void approveGradeReturnRevertsAndLogs() throws Exception {
        long courseId = createCourse("GE9304");
        Grade grade = new Grade();
        grade.setEnrollmentId(TEST_ID_BASE + 1);
        grade.setStudentId(TEST_ID_BASE + 1);
        grade.setCourseId(courseId);
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(TEST_ID_BASE + 1);
        jdbcTemplate.update("UPDATE grade SET published_at = NOW() WHERE enrollment_id = ?",
                TEST_ID_BASE + 1);

        String appId = submitAndExtract("R", "{\"teachingClassId\":" + courseId + ","
                + "\"reason\":\"学生成绩核算有误需退回重录\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));

        Integer unpublished = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade WHERE enrollment_id = ? AND published_at IS NULL",
                Integer.class, TEST_ID_BASE + 1);
        assertThat(unpublished).isEqualTo(1);
        Integer logs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade_change_log WHERE grade_id = ("
                        + "SELECT id FROM grade WHERE enrollment_id = ?)", Integer.class, TEST_ID_BASE + 1);
        assertThat(logs).isGreaterThanOrEqualTo(1);
    }

    @Test
    void approveProfileUpdateChangesPhone() throws Exception {
        String appId = submitAndExtract("M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13811112222\"}],"
                + "\"reason\":\"手机号变更申请\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));

        String phone = jdbcTemplate.queryForObject(
                "SELECT phone FROM teacher WHERE id = ?", String.class, teacherId);
        assertThat(phone).isEqualTo("13811112222");
    }

    @Test
    void approveStudentProfileUpdateChangesPhone() throws Exception {
        // 2026-12-12 拍板扩展:学生 M 类(联系方式)提交→审核通过→StudentProfilePort 更新学生档案
        ObjectNode body = objectMapper.createObjectNode();
        body.put("type", "M");
        body.set("payload", objectMapper.readTree(
                "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13711112222\"}],\"reason\":\"学生联系方式变更\"}"));
        MvcResult created = mockMvc.perform(post("/api/applications")
                        .session(studentSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String appId = objectMapper.readTree(created.getResponse().getContentAsString())
                .path("data").path("appId").asText();

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));

        String phone = jdbcTemplate.queryForObject(
                "SELECT phone FROM student WHERE id = ?", String.class, STUDENT_ID);
        assertThat(phone).isEqualTo("13711112222");
        // 申请落库申请人应为学号
        assertThat(applicationRepository.findById(appId).orElseThrow().getApplicantId())
                .isEqualTo(STUDENT_NO);
    }

    @Test
    void profileOversizedFieldFailsWith7005AndRollsBack() throws Exception {
        // 提交层只校验字段白名单(name 等黑名单字段已由提交层 7002 拦截,见 ApplicationSubmitTest);
        // 白名单字段超列宽在审核副作用阶段 7005 回滚(ProfilePortImpl 列宽终检)
        String oversized = "超".repeat(51);
        String appId = submitAndExtract("M", "{\"fields\":[{\"field\":\"title\",\"newValue\":\"" + oversized + "\"}],"
                + "\"reason\":\"职称超长应被拒\"}");

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(7005));

        // 回滚:申请保持待审核,超长字段未生效
        assertThat(applicationRepository.findById(appId).orElseThrow().getStatus()).isEqualTo("PENDING");
        String title = jdbcTemplate.queryForObject(
                "SELECT title FROM teacher WHERE id = ?", String.class, teacherId);
        assertThat(title).isNotEqualTo(oversized);
    }

    @Test
    void rejectRequiresReasonAndSkipsSideEffect() throws Exception {
        long before = courseRepository.count();
        String appId = submitAndExtract("X", "{\"courseName\":\"驳回课程\",\"natureCode\":\"必修\","
                + "\"hours\":32,\"credits\":2,\"capacity\":50,\"majors\":[\"0101\"],\"semester\":\"" + SEMESTER_D + "\"}");

        // 驳回原因必填:7002
        mockMvc.perform(review(appId, "{\"action\":\"REJECT\"}"))
                .andExpect(jsonPath("$.code").value(7002));

        mockMvc.perform(review(appId, "{\"action\":\"REJECT\",\"reason\":\"培养方案已含同类课程\"}"))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.rejectReason").value("培养方案已含同类课程"));

        // 驳回不产生副作用
        assertThat(courseRepository.count()).isEqualTo(before);
    }

    @Test
    void reviewGuardsTerminalInvalidAndUnknown() throws Exception {
        String appId = submitAndExtract("R", "{\"teachingClassId\":990001,"
                + "\"reason\":\"终态守卫测试理由\"}");

        mockMvc.perform(review(appId, "{\"action\":\"DELETE\"}"))
                .andExpect(jsonPath("$.code").value(9000));

        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(0));
        // 终态再审核:7003
        mockMvc.perform(review(appId, "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(7003));
        mockMvc.perform(review(appId, "{\"action\":\"REJECT\",\"reason\":\"再次审核\"}"))
                .andExpect(jsonPath("$.code").value(7003));

        // 申请不存在:7007
        mockMvc.perform(review("SQX990101999", "{\"action\":\"APPROVE\"}"))
                .andExpect(jsonPath("$.code").value(7007));
    }

    /** 教师提交并返回申请号 */
    private String submitAndExtract(String type, String payloadJson) throws Exception {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("type", type);
        body.set("payload", objectMapper.readTree(payloadJson));
        MvcResult result = mockMvc.perform(post("/api/applications")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.appId");
    }

    private org.springframework.test.web.servlet.RequestBuilder review(String appId, String bodyJson) {
        return post("/api/applications/" + appId + "/review")
                .session(adminSession)
                .contentType(MediaType.APPLICATION_JSON)
                .content(bodyJson)
                .with(csrf().asHeader());
    }

    private Application pendingApplication(String type, String payload) {
        Application application = new Application();
        application.setAppId("SQ" + type + "990101001");
        application.setType(type);
        application.setApplicantId(teacherNo);
        application.setPayload(payload);
        return application;
    }

    /** 管理员建课程(测试学期隔离,编号自由段) */
    private long createCourse(String courseNo) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"D11审核课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"" + SEMESTER_D + "\""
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

    private void createAccount(String username, Role role) {
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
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
