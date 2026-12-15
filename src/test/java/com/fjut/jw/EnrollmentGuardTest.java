package com.fjut.jw;

import com.fjut.jw.course.internal.model.CourseSchedule;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.MajorApi;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 二期验收走查加固自测(2026-12-14 拍板):选课三道实时校验——
 * 学分上限 5010(每学期已选合计 ≤20 固定值,其他学期不计入,退课释放额度)、
 * 时间冲突 5011(同星期+节次相交+周次相交)、教室占用 5012(同学期同场地时段被其他课程占用);
 * 无排课记录课程放行(仅受学分约束)。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EnrollmentGuardTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private EnrollmentEventRepository eventRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private CourseScheduleRepository scheduleRepository;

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

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private MajorApi majorApi;

    private String csCollegeId;

    private String csMajorId;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        createdCourseIds.clear();
        createdScheduleIds.clear();
        createdStudentIds.clear();
        createdTeacherNos.clear();
        createdStudentNos.clear();
        createdUsernames.clear();
        createAccount("admin_guard", "Passw0rd", Role.ADMIN, 1);
        adminSession = login("admin_guard", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        // 排课行按本测试创建的 id 精确删除,不触碰共享库中的其他排课数据
        createdScheduleIds.forEach(scheduleRepository::deleteById);
        jdbcTemplate.update("DELETE g FROM grade g JOIN enrollment e ON g.enrollment_id = e.id");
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
        accountRepository.findByUsername("admin_guard").ifPresent(accountRepository::delete);
    }

    @Test
    void creditLimit_blocksBeyond20_andDropReleasesQuota() throws Exception {
        long teacherId = createTeacher("学分守门甲");
        MockHttpSession student = createAndLoginStudent("学分守门生");
        long courseA = createOpenCourse("CS9601", 60, teacherId, "10.0", "2026-2027-1");
        long courseB = createOpenCourse("CS9602", 60, teacherId, "10.0", "2026-2027-1");
        long courseC = createOpenCourse("CS9603", 60, teacherId, "0.5", "2026-2027-1");

        // 10 + 10 = 20 恰好到达上限,允许
        Long enrollA = enrollOk(student, courseA);
        enrollOk(student, courseB);

        // 20 + 0.5 > 20 拒绝
        mockMvc.perform(post("/api/enrollments").session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseC + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5010))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("20 学分上限")));

        // 退掉 A 释放额度后,C 可选(10 + 0.5)
        mockMvc.perform(post("/api/enrollments/" + enrollA + "/drop").session(student)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        enrollOk(student, courseC);
    }

    @Test
    void timeConflict_rejected5011_withReason() throws Exception {
        long teacherId = createTeacher("时间守门乙");
        MockHttpSession student = createAndLoginStudent("时间守门生");
        long courseA = createOpenCourse("CS9611", 60, teacherId, "2.0", "2026-2027-1");
        long courseB = createOpenCourse("CS9612", 60, teacherId, "2.0", "2026-2027-1");

        // A 周一第1~2节(1-16周);B 周一第2~3节(10-16周):节次相交于第2节、周次相交于10~16
        createSchedule(courseA, 1, 1, 2, "1-16", "V9011");
        createSchedule(courseB, 1, 2, 3, "10-16", "V9012");

        enrollOk(student, courseA);
        MvcResult result = mockMvc.perform(post("/api/enrollments").session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseB + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5011))
                .andReturn();
        String message = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.message");
        // 拦截原因须指名冲突课程与具体时段(周几/节次)
        assertThat(message).contains("选课校验课程").contains("周一").contains("节");
    }

    @Test
    void venueConflict_rejected5012_beforeAnyEnrollment() throws Exception {
        long teacherId = createTeacher("场地守门丙");
        MockHttpSession student = createAndLoginStudent("场地守门生");
        long courseA = createOpenCourse("CS9621", 60, teacherId, "2.0", "2026-2027-1");
        long courseB = createOpenCourse("CS9622", 60, teacherId, "2.0", "2026-2027-1");

        // 两门课共用教室 V9013:节次 3~4 与 4~5 相交于第4节,占用冲突与是否有人选课无关
        createSchedule(courseA, 2, 3, 4, "1-16", "V9013");
        createSchedule(courseB, 2, 4, 5, "1-16", "V9013");

        MvcResult result = mockMvc.perform(post("/api/enrollments").session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseB + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(5012))
                .andReturn();
        String message = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8),
                "$.message");
        assertThat(message).contains("V9013").contains("占用");
    }

    @Test
    void courseWithoutSchedule_skipsConflictChecks() throws Exception {
        long teacherId = createTeacher("无排课守门丁");
        MockHttpSession student = createAndLoginStudent("无排课守门生");
        long scheduled = createOpenCourse("CS9631", 60, teacherId, "2.0", "2026-2027-1");
        long unscheduled = createOpenCourse("CS9632", 60, teacherId, "2.0", "2026-2027-1");

        createSchedule(scheduled, 3, 1, 2, "1-16", "V9014");
        // 无排课课程直接可选(拍板口径:毕业论文类/未排课放行,仅受学分上限约束)
        enrollOk(student, unscheduled);
    }

    @Test
    void crossSemesterCredits_notCountedTowardCap() throws Exception {
        long teacherId = createTeacher("跨期守门戊");
        MockHttpSession student = createAndLoginStudent("跨期守门生");
        long lastTerm = createOpenCourse("CS9641", 60, teacherId, "10.0", "2025-2026-2");
        long thisTerm = createOpenCourse("CS9642", 60, teacherId, "10.0", "2026-2027-1");

        // 上学期已选 10 学分不计入本学期额度,本学期 10 学分仍可选
        enrollOk(student, lastTerm);
        enrollOk(student, thisTerm);
    }

    // ---------------------------------------------------------------- fixtures

    private Long enrollOk(MockHttpSession student, long courseId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/enrollments").session(student)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("已选"))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.enrollmentId"));
    }

    private Long createSchedule(long courseId, int dayOfWeek, int sectionStart, int sectionEnd,
                                String weeks, String venueId) {
        CourseSchedule schedule = new CourseSchedule();
        schedule.setCourseId(courseId);
        schedule.setSemester("2026-2027-1");
        schedule.setDayOfWeek(dayOfWeek);
        schedule.setSectionStart(sectionStart);
        schedule.setSectionEnd(sectionEnd);
        schedule.setWeeks(weeks);
        schedule.setVenueId(venueId);
        CourseSchedule saved = scheduleRepository.saveAndFlush(schedule);
        createdScheduleIds.add(saved.getId());
        return saved.getId();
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
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        createdTeacherNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        return id;
    }

    private long createOpenCourse(String courseNo, int capacity, long teacherId,
                                  String credits, String semester) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"选课校验课程\",\"credits\":" + credits
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"" + semester + "\""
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
        // 关联账户初始密码为学号后 6 位
        String initialPassword = generatedNo.substring(generatedNo.length() - 6);
        return login(generatedNo, initialPassword);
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
