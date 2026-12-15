package com.fjut.jw;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.VenueBooking;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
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
import java.time.format.DateTimeFormatter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-10 六类申请提交自测:POST /api/applications。
 * ①X/T/Y/C/R/M 各类型成功提交,SQ 申请号按类别码+当日流水生成且跨类型独立;
 * ②X 类面向专业经 MajorApi 校验存在;T 类现课可空=纯停课;
 * ③C 类仅原申请人可撤(booking 引用存在且占用中);
 * ④必填缺失 7002、非法类型 7001、越权发起 7004 且不落库
 *   (2026-12-12 拍板扩展:教师全部六类,学生仅 Y/C/M 三类,管理员无申请)。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApplicationSubmitTest {

    private static final DateTimeFormatter YYMMDD = DateTimeFormatter.ofPattern("yyMMdd");

    /** 测试教师工号(99D 段隔离),也是 application.applicant_id */
    private static final String TEACHER_NO = "99D01001";
    private static final String OTHER_TEACHER_NO = "99D09999";
    /** 测试学生主键(99D 段隔离),学生提交申请时 applicant_id 取其学号 */
    private static final Long STUDENT_ID = 999999L;
    private static final String STUDENT_NO = "S0101032099911";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private VenueBookingRepository venueBookingRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private MockHttpSession teacherSession;
    private MockHttpSession adminSession;
    private MockHttpSession studentSession;

    private Long teacherId;

    /** createBooking 的隔离申请号序号 */
    private final java.util.concurrent.atomic.AtomicInteger bookingSeq = new java.util.concurrent.atomic.AtomicInteger(1);

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();

        jdbcTemplate.update("DELETE FROM teacher WHERE teacher_no IN (?, ?)", TEACHER_NO, OTHER_TEACHER_NO);
        jdbcTemplate.update(
                "INSERT INTO teacher (teacher_no, name, gender, department, status) VALUES (?, ?, ?, ?, ?)",
                TEACHER_NO, "D10教师", "男", "计算机学院", "在职");
        teacherId = jdbcTemplate.queryForObject(
                "SELECT id FROM teacher WHERE teacher_no = ?", Long.class, TEACHER_NO);
        // 他人教师仅作 C 类越权账本的归属人,不建账户
        jdbcTemplate.update(
                "INSERT INTO teacher (teacher_no, name, gender, department, status) VALUES (?, ?, ?, ?, ?)",
                OTHER_TEACHER_NO, "D10他人", "女", "计算机学院", "在职");

        createAccount("teacher_d10", Role.TEACHER, teacherId);
        createAccount("admin_d10", Role.ADMIN, null);
        createAccount("student_d10", Role.STUDENT, STUDENT_ID);
        jdbcTemplate.update("DELETE FROM student WHERE id = ?", STUDENT_ID);
        jdbcTemplate.update(
                "INSERT INTO student (id, student_no, name, gender, class_name, major, grade_year, status, enroll_date)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                STUDENT_ID, STUDENT_NO, "D10学生", "男", "计算机2401", "计算机科学与技术",
                2025, "在读", LocalDate.of(2025, 9, 1));
        teacherSession = login("teacher_d10");
        adminSession = login("admin_d10");
        studentSession = login("student_d10");
    }

    @AfterEach
    void tearDown() {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        jdbcTemplate.update("DELETE FROM teacher WHERE teacher_no IN (?, ?)", TEACHER_NO, OTHER_TEACHER_NO);
        jdbcTemplate.update("DELETE FROM student WHERE id = ?", STUDENT_ID);
        accountRepository.findByUsername("teacher_d10").ifPresent(accountRepository::delete);
        accountRepository.findByUsername("admin_d10").ifPresent(accountRepository::delete);
        accountRepository.findByUsername("student_d10").ifPresent(accountRepository::delete);
    }

    @Test
    void submitNewCourseGeneratesSqAppIdAndValidatesMajor() throws Exception {
        String today = LocalDate.now().format(YYMMDD);
        String payload = "{\"courseName\":\"云计算导论\",\"natureCode\":\"必修\",\"hours\":48,"
                + "\"credits\":3,\"capacity\":60,\"majors\":[\"0101\"],\"semester\":\"2026-1\"}";

        MvcResult first = submit(teacherSession, "X", payload)
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId").value("SQX" + today + "001"))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andReturn();
        // 同类型同日流水递增,申请号规则 SQ+类别码+yyMMdd+流水3位
        submit(teacherSession, "X", payload)
                .andExpect(jsonPath("$.data.appId").value("SQX" + today + "002"));

        // payload 原样落库(MySQL 归一化 JSON 冒号后带空格,去空格比对)
        String appId = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("data").path("appId").asText();
        String stored = jdbcTemplate.queryForObject(
                "SELECT payload FROM application WHERE app_id = ?", String.class, appId);
        assertThat(stored.replace(" ", "")).contains("\"courseName\":\"云计算导论\"");

        Application saved = applicationRepository.findById(appId).orElseThrow();
        assertThat(saved.getType()).isEqualTo("X");
        assertThat(saved.getApplicantId()).isEqualTo(TEACHER_NO);
        assertThat(saved.getStatus()).isEqualTo("PENDING");
        assertThat(saved.getReviewerId()).isNull();

        // X 类面向专业不存在:7002
        submit(teacherSession, "X", "{\"courseName\":\"测试\",\"natureCode\":\"必修\",\"hours\":16,"
                + "\"credits\":1,\"capacity\":30,\"majors\":[\"9999\"],\"semester\":\"2026-1\"}")
                .andExpect(jsonPath("$.code").value(7002));
    }

    @Test
    void submitRescheduleSupportsPureStop() throws Exception {
        // 调课:原课(scheduleId 定位排课行)+ 现课完整时间槽
        submit(teacherSession, "T", "{\"teachingClassId\":990001,"
                + "\"original\":{\"scheduleId\":990123,\"weekday\":1,\"startPeriod\":1,\"weeks\":\"1-16\"},"
                + "\"replacement\":{\"weekday\":3,\"startPeriod\":2,\"endPeriod\":3,"
                + "\"weeks\":\"1-16\",\"venueId\":\"GJ010101\"},\"reason\":\"教研会议冲突\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQT")));

        // 纯停课:replacement 为 null
        submit(teacherSession, "T", "{\"teachingClassId\":990001,"
                + "\"original\":{\"scheduleId\":990124,\"weekday\":2,\"startPeriod\":3,\"weeks\":\"1-16\"},"
                + "\"replacement\":null,\"reason\":\"公出停课\"}")
                .andExpect(jsonPath("$.code").value(0));

        // 缺原课结构:7002
        submit(teacherSession, "T", "{\"teachingClassId\":990001,"
                + "\"replacement\":{\"weekday\":3,\"startPeriod\":2,\"endPeriod\":3,"
                + "\"weeks\":\"1-16\",\"venueId\":\"GJ010101\"},\"reason\":\"缺原课\"}")
                .andExpect(jsonPath("$.code").value(7002));
    }

    @Test
    void submitVenueBookingThenCancelByOriginalApplicant() throws Exception {
        submit(teacherSession, "Y", "{\"venueId\":\"GJ010101\",\"bookDate\":\"2099-01-01\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"学科竞赛集训\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQY")));

        // 造本人 Y 类申请与占用账本,C 类引用撤销成功
        long ownBookingId = createBooking(TEACHER_NO, "GJ010101", LocalDate.of(2099, 1, 2), 3, 4, "ACTIVE");
        submit(teacherSession, "C", "{\"bookingId\":" + ownBookingId + "}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQC")));

        // booking 不存在:7002
        submit(teacherSession, "C", "{\"bookingId\":999999999}")
                .andExpect(jsonPath("$.code").value(7002));

        // 他人 Y 类申请产生的占用:仅原申请人可撤,7002
        long othersBookingId = createBooking(OTHER_TEACHER_NO, "GJ010101", LocalDate.of(2099, 1, 3), 1, 2, "ACTIVE");
        submit(teacherSession, "C", "{\"bookingId\":" + othersBookingId + "}")
                .andExpect(jsonPath("$.code").value(7002));
    }

    @Test
    void submitGradeReturnAndProfileUpdate() throws Exception {
        submit(teacherSession, "R", "{\"teachingClassId\":990001,\"reason\":\"成绩录入错误需退回\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQR")));

        submit(teacherSession, "M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13800000000\"}],"
                + "\"reason\":\"手机号变更\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQM")));

        // M 类字段变更数组为空:7002
        submit(teacherSession, "M", "{\"fields\":[],\"reason\":\"空变更\"}")
                .andExpect(jsonPath("$.code").value(7002));
    }

    @Test
    void missingRequiredFieldsRejectedWith7002() throws Exception {
        // X 缺课程名
        submit(teacherSession, "X", "{\"natureCode\":\"必修\",\"hours\":16,\"credits\":1,"
                + "\"capacity\":30,\"majors\":[\"0101\"],\"semester\":\"2026-1\"}")
                .andExpect(jsonPath("$.code").value(7002));
        // Y 日期格式非法
        submit(teacherSession, "Y", "{\"venueId\":\"GJ010101\",\"bookDate\":\"2099/01/01\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"格式非法\"}")
                .andExpect(jsonPath("$.code").value(7002));
        // R 缺理由
        submit(teacherSession, "R", "{\"teachingClassId\":990001}")
                .andExpect(jsonPath("$.code").value(7002));
        // payload 整体缺失
        submit(teacherSession, "Y", null)
                .andExpect(jsonPath("$.code").value(7002));
    }

    @Test
    void invalidTypeRejectedWith7001() throws Exception {
        submit(teacherSession, "Z", "{\"reason\":\"任意内容\"}")
                .andExpect(jsonPath("$.code").value(7001));
        assertThat(applicationRepository.count()).isZero();
    }

    @Test
    void adminSubmitDeniedWith7004() throws Exception {
        submit(adminSession, "X", "{\"courseName\":\"越权课程\",\"natureCode\":\"必修\",\"hours\":16,"
                + "\"credits\":1,\"capacity\":30,\"majors\":[\"0101\"],\"semester\":\"2026-1\"}")
                .andExpect(jsonPath("$.code").value(7004));
        assertThat(applicationRepository.count()).isZero();
    }

    @Test
    void studentSubmitPermissions() throws Exception {
        // 2026-12-12 拍板扩展:学生可发起 Y/C/M(M 仅联系方式字段)
        submit(studentSession, "Y", "{\"venueId\":\"GJ010101\",\"bookDate\":\"2099-01-05\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"社团活动借用\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQY")));
        submit(studentSession, "M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13900000000\"}],"
                + "\"reason\":\"学生联系方式变更\"}")
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.appId", startsWith("SQM")));
        // 学生发起 X/T/R 仍 7004
        submit(studentSession, "X", "{\"courseName\":\"越权课程\",\"natureCode\":\"必修\",\"hours\":16,"
                + "\"credits\":1,\"capacity\":30,\"majors\":[\"0101\"],\"semester\":\"2026-1\"}")
                .andExpect(jsonPath("$.code").value(7004));
        submit(studentSession, "T", "{\"teachingClassId\":990001,\"original\":{\"scheduleId\":1,"
                + "\"weekday\":1,\"startPeriod\":1,\"weeks\":\"1-16\"},\"reason\":\"学生越权调课\"}")
                .andExpect(jsonPath("$.code").value(7004));
        submit(studentSession, "R", "{\"teachingClassId\":990001,\"reason\":\"学生越权成绩返回\"}")
                .andExpect(jsonPath("$.code").value(7004));
        // 学生 M 越白名单字段(职称) 7002
        submit(studentSession, "M", "{\"fields\":[{\"field\":\"title\",\"newValue\":\"讲师\"}],"
                + "\"reason\":\"学生越权字段\"}")
                .andExpect(jsonPath("$.code").value(7002));
        // 教师 M 黑名单字段(姓名) 7002:白名单仅 phone/email/title/qualification
        submit(teacherSession, "M", "{\"fields\":[{\"field\":\"name\",\"newValue\":\"越权改名\"}],"
                + "\"reason\":\"申请改姓名应被拒\"}")
                .andExpect(jsonPath("$.code").value(7002));
        // 落库核验:仅 2 条(学生 Y/M)
        assertThat(applicationRepository.count()).isEqualTo(2);
    }

    private org.springframework.test.web.servlet.ResultActions submit(MockHttpSession session, String type,
                                                                      String payloadJson) throws Exception {
        com.fasterxml.jackson.databind.node.ObjectNode body = objectMapper.createObjectNode();
        body.put("type", type);
        if (payloadJson == null) {
            body.putNull("payload");
        } else {
            body.set("payload", objectMapper.readTree(payloadJson));
        }
        return mockMvc.perform(post("/api/applications")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());
    }

    /** 造一条占用账本并回填其归属 Y 类申请(申请人为指定工号),返回 booking 主键 */
    private long createBooking(String applicantNo, String venueId, LocalDate bookDate,
                               int startPeriod, int endPeriod, String status) {
        // app_id ≤12 字符,SQY+99隔离段+5位序号
        Application source = new Application();
        source.setAppId(String.format("SQY99%05d", bookingSeq.getAndIncrement()));
        source.setType("Y");
        source.setApplicantId(applicantNo);
        source.setPayload("{\"venueId\":\"" + venueId + "\"}");
        applicationRepository.save(source);

        VenueBooking booking = new VenueBooking();
        booking.setAppId(source.getAppId());
        booking.setVenueId(venueId);
        booking.setBookDate(bookDate);
        booking.setStartPeriod(startPeriod);
        booking.setEndPeriod(endPeriod);
        booking.setStatus(status);
        VenueBooking saved = venueBookingRepository.save(booking);
        return saved.getBookingId();
    }

    private void createAccount(String username, Role role, Long refId) {
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("12345678a"));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
