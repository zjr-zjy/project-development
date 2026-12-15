package com.fjut.jw;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-13 申请查询自测:GET /api/applications/my(教师"我的申请",仅本人)与
 * GET /api/applications(管理员审核台全量);status/type 可选筛选,分页 page 从 1 起,size 上限 100。
 * 其他角色访问分别 403;payload 随条目返回供前端渲染明细。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApplicationQueryTest {

    private static final String TEACHER_NO = "T01201";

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
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private MajorApi majorApi;

    /** 01 学院首个专业(工号自动生成归属与清理前缀,MajorDto.id 为字符串契约) */
    private MajorDto csMajor;

    private MockHttpSession teacherSession;
    private MockHttpSession adminSession;
    private MockHttpSession studentSession;

    private final List<String> usernames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        usernames.clear();
        cleanupTeachers();

        createAccount("admin_d13", Role.ADMIN, null);
        createAccount("student_d13", Role.STUDENT, 999998L);
        jdbcTemplate.update(
                "INSERT INTO student (id, student_no, name, gender, class_name, major, grade_year, status, enroll_date)"
                        + " VALUES (999998, '99D2025002', 'D13学生', '男', '计算机2401', '计算机科学与技术',"
                        + " 2025, '在读', '2025-09-01')");
        adminSession = login("admin_d13", "Passw0rd");
        studentSession = login("student_d13", "Passw0rd");

        String teacherNo = createTeacher(TEACHER_NO, "D13查询教师");
        // 关联账户初始密码为工号后 6 位
        teacherSession = login(teacherNo, teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
    }

    @AfterEach
    void tearDown() {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        cleanupTeachers();
        jdbcTemplate.update("DELETE FROM student WHERE id = 999998");
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    /** 按自动工号前缀(T+01+专业号+2026)清理教师与联动账户,防重跑残留 */
    private void cleanupTeachers() {
        String prefix = "T01" + csMajor().majorNo() + "2026";
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(prefix))
                .forEach(teacherRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(prefix))
                .forEach(accountRepository::delete);
    }

    @Test
    void myReturnsOnlyOwnApplicationsDesc() throws Exception {
        String mAppId = submit("M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13899990001\"}],"
                + "\"reason\":\"手机号变更申请\"}");
        String rAppId = submit("R", "{\"teachingClassId\":990001,\"reason\":\"成绩核对后申请退回\"}");
        // 他人申请(仓库直造)
        applicationRepository.save(otherApplication("SQM990101901"));

        mockMvc.perform(get("/api/applications/my").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items[0].appId").value(rAppId))
                .andExpect(jsonPath("$.data.items[1].appId").value(mAppId))
                .andExpect(jsonPath("$.data.items[0].status").value("PENDING"))
                // payload 随条目返回,供前端渲染明细
                .andExpect(jsonPath("$.data.items[0].payload").isNotEmpty());
    }

    @Test
    void myFiltersByStatusAndType() throws Exception {
        submit("M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13899990002\"}],"
                + "\"reason\":\"手机号变更申请\"}");
        submit("R", "{\"teachingClassId\":990001,\"reason\":\"成绩核对后申请退回\"}");

        mockMvc.perform(get("/api/applications/my").session(teacherSession)
                        .param("type", "R"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].type").value("R"));

        // 审核一条后按状态筛
        String appId = submit("M", "{\"fields\":[{\"field\":\"email\",\"newValue\":\"d13@test.fjut.edu.cn\"}],"
                + "\"reason\":\"邮箱变更申请\"}");
        mockMvc.perform(post("/api/applications/" + appId + "/review")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"REJECT\",\"reason\":\"信息与档案重复,请补充说明\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/applications/my").session(teacherSession)
                        .param("status", "REJECTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.data.items[0].rejectReason").value("信息与档案重复,请补充说明"));
    }

    @Test
    void myAllowsTeacherAndStudent_adminDenied() throws Exception {
        // 2026-12-12 拍板扩展:学生可查本人申请(Y/C/M),my 对学生开放 200
        mockMvc.perform(get("/api/applications/my").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(0));
        // 管理员无本人申请概念:403
        mockMvc.perform(get("/api/applications/my").session(adminSession))
                .andExpect(status().isForbidden());
        // 教师访问全量:403
        mockMvc.perform(get("/api/applications").session(teacherSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void allReturnsAllWithPagination() throws Exception {
        submit("M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13899990003\"}],"
                + "\"reason\":\"手机号变更申请\"}");
        applicationRepository.save(otherApplication("SQM990101901"));
        applicationRepository.save(otherApplication("SQM990101902"));

        mockMvc.perform(get("/api/applications").session(adminSession)
                        .param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.page").value(1));

        mockMvc.perform(get("/api/applications").session(adminSession)
                        .param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.page").value(2));
    }

    @Test
    void myBookings_returnsOwnActiveBookingsForCancelDropdown() throws Exception {
        // 教师提交 Y 预约并通过 → my-bookings 返回 ACTIVE 占用(占用ID可查询,走查补齐)
        String yAppId = submit("Y", "{\"venueId\":\"GJ01-302\",\"bookDate\":\"2099-01-10\","
                + "\"startPeriod\":3,\"endPeriod\":4,\"reason\":\"D13场地预约占用查询用例\"}");
        review(yAppId, "APPROVE");
        MvcResult result = mockMvc.perform(get("/api/applications/my-bookings").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].appId").value(yAppId))
                .andExpect(jsonPath("$.data[0].venueId").value("GJ01-302"))
                .andExpect(jsonPath("$.data[0].bookDate").value("2099-01-10"))
                .andExpect(jsonPath("$.data[0].startPeriod").value(3))
                .andExpect(jsonPath("$.data[0].endPeriod").value(4))
                .andReturn();
        // bookingId 随占用行返回(Long 主键按 LA-01 序列化为字符串),前端据此填 C 类撤销
        String bookingId = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data[0].bookingId");

        // 学生本人 Y 预约通过 → 教师列表不含学生占用,学生列表恰 1 条(归属隔离)
        String y2AppId = submitAs(studentSession, "Y", "{\"venueId\":\"GJ01-303\",\"bookDate\":\"2099-01-11\","
                + "\"startPeriod\":1,\"endPeriod\":2,\"reason\":\"D13学生场地预约\"}");
        review(y2AppId, "APPROVE");
        mockMvc.perform(get("/api/applications/my-bookings").session(teacherSession))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/applications/my-bookings").session(studentSession))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].venueId").value("GJ01-303"))
                .andExpect(jsonPath("$.data[0].appId").value(y2AppId));

        // 用查询到的 bookingId 提交 C 撤销并通过 → 占用置 CANCELLED,下拉即不再可选
        String cAppId = submit("C", "{\"bookingId\":" + bookingId + "}");
        review(cAppId, "APPROVE");
        mockMvc.perform(get("/api/applications/my-bookings").session(teacherSession))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(0));

        // 管理员无申请入口:1005(HTTP 403,与 /my 口径一致)
        mockMvc.perform(get("/api/applications/my-bookings").session(adminSession))
                .andExpect(status().isForbidden());
    }

    /** 他人(库中不存在账户的教师)申请 */
    private Application otherApplication(String appId) {
        Application application = new Application();
        application.setAppId(appId);
        application.setType("M");
        application.setApplicantId("T09999");
        application.setPayload("{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13899990009\"}],\"reason\":\"他人申请\"}");
        return application;
    }

    private String submit(String type, String payloadJson) throws Exception {
        return submitAs(teacherSession, type, payloadJson);
    }

    /** 指定会话提交(学生 Y/C/M 放开口径,2026-12-12 拍板) */
    private String submitAs(MockHttpSession session, String type, String payloadJson) throws Exception {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("type", type);
        body.set("payload", objectMapper.readTree(payloadJson));
        MvcResult result = mockMvc.perform(post("/api/applications")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.appId");
    }

    /** 管理员审核(APPROVE 无需理由) */
    private void review(String appId, String action) throws Exception {
        mockMvc.perform(post("/api/applications/" + appId + "/review")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"" + action + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private String createTeacher(String teacherNo, String name) throws Exception {
        String csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajor().id() + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        usernames.add(generatedNo);
        return generatedNo;
    }

    /** 01 学院首个专业懒加载缓存(工号自动生成归属与清理前缀) */
    private MajorDto csMajor() {
        if (csMajor == null) {
            csMajor = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow();
        }
        return csMajor;
    }

    private void createAccount(String username, Role role, Long refId) {
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
        usernames.add(username);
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
