package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LE-07 二期性能验收(角色 E):在 B-11 演示种子规模(jw_dev 12600 学生/200 教师/12805 账户)
 * 下计量二期核心查询接口的 P95 响应时间,走 MockMvc 真实 HTTP 层(过滤器链+事务)。
 * 口径承接《需求分析报告》表 6-1/8-2(LE-04 同源):95% 查询 ≤ 2s、1 万行级分页单页 ≤ 1s。
 * 计量场景:①学生三视角课表(35 人班级 2 门选课背景) ②班级课表(选课并集去重)
 * ③教师课表 ④空教室查询(638 场地全集减占用) ⑤点名册(D-12,种子班级 35 人名册)
 * ⑥种子规模学生分页(12598 行库表,单页 50)。
 * 隔离段:学期 2099-2095-1/课程 LE7Pxx/管理员 admin_le07;复用种子教师 T0101012020001/T0101012020002 与
 * 种子班级 0101-2022-1(查库定位主键,清理只删测试课程/排课/选课,不动种子主数据)。
 * 依赖:jw_dev 已执行 SeedDataRunner(幂等,缺失时本测试 BeforeEach 跳过种子断言并提示)。
 */
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=10")
@AutoConfigureMockMvc
class Phase2PerformanceTest {

    private static final String SEMESTER = "2099-2095-1";
    private static final String CLASS_NAME = "0101-2022-1";
    private static final String TEACHER_A_NO = "T0101012020001";
    private static final String TEACHER_B_NO = "T0101012020002";
    private static final String COURSE_A_NO = "LE7P01";
    private static final String COURSE_B_NO = "LE7P02";
    private static final String VENUE_MAIN = "GJ01-302";
    private static final String VENUE_ALT = "GJ01-108";
    private static final String ADMIN_USERNAME = "admin_le07";

    /** 验收线(NFR 口径):查询类 95 分位 ≤ 2s;分页单页 ≤ 1s */
    private static final long QUERY_P95_BUDGET_MS = 2000;
    private static final long PAGE_BUDGET_MS = 1000;
    /** 计量轮次:P95 取 ceil(0.95*n)-1 索引 */
    private static final int ROUNDS = 20;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UserAccountRepository accountRepository;
    @Autowired
    private SemesterRepository semesterRepository;
    @Autowired
    private com.fjut.jw.course.internal.repository.SemesterConfigRepository semesterConfigRepository;
    @Autowired
    private CourseRepository courseRepository;
    @Autowired
    private CourseScheduleRepository scheduleRepository;
    @Autowired
    private EnrollmentRepository enrollmentRepository;
    @Autowired
    private TeacherRepository teacherRepository;

    private MockHttpSession adminSession;
    private MockHttpSession teacherASession;
    private MockHttpSession studentSession;
    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private long studentAId;
    private String seedStudentNo;

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftover();
        createSemesterMaster();
        createAccount(ADMIN_USERNAME, "12345678a", Role.ADMIN, null);
        adminSession = login(ADMIN_USERNAME, "12345678a");
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        // 种子背景断言:B-11 种子必须已在 jw_dev(教师 200 = 01 学院 80 + 02 学院 60 + 03 学院 60)
        Integer teacherCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM teacher WHERE teacher_no LIKE 'T0%'", Integer.class);
        Integer studentCount = jdbcTemplate.queryForObject(
                // 14 位新格式学号:入学年份位于第 8~11 位(S+学院号2+专业号4+年份4+流水3)
                "SELECT COUNT(*) FROM student WHERE student_no LIKE 'S%' AND SUBSTRING(student_no, 8, 4) = '2022'",
                Integer.class);
        assertThat(teacherCount).as("B-11 种子教师缺失,请以 dev profile + jw.seed.enabled=true 启动一次")
                .isGreaterThanOrEqualTo(200);
        assertThat(studentCount).as("B-11 种子学生缺失,请以 dev profile + jw.seed.enabled=true 启动一次")
                .isGreaterThanOrEqualTo(2000);

        // 复用种子教师与种子班级学生(仅查库定位,不造不删)
        Long teacherAId = teacherRepository.findAll().stream()
                .filter(t -> TEACHER_A_NO.equals(t.getTeacherNo()))
                .findFirst().orElseThrow().getId();
        Long teacherBId = teacherRepository.findAll().stream()
                .filter(t -> TEACHER_B_NO.equals(t.getTeacherNo()))
                .findFirst().orElseThrow().getId();
        seedStudentNo = jdbcTemplate.queryForObject(
                "SELECT student_no FROM student WHERE class_name = ? ORDER BY student_no LIMIT 1",
                String.class, CLASS_NAME);
        studentAId = jdbcTemplate.queryForObject(
                "SELECT id FROM student WHERE student_no = ?", Long.class, seedStudentNo);

        // 测试课程与排课(挂种子教师名下,清理时随课程删除)
        createCourse(COURSE_A_NO, "LE07性能课程A", teacherAId);
        createCourse(COURSE_B_NO, "LE07性能课程B", teacherBId);
        createSchedule(createdCourseIds.get(0), 1, 1, 2, VENUE_MAIN);
        createSchedule(createdCourseIds.get(1), 2, 3, 4, VENUE_ALT);

        // 种子班级 35 人选 2 门课,作为课表/点名册的数据背景
        List<String> classmateNos = jdbcTemplate.queryForList(
                "SELECT student_no FROM student WHERE class_name = ? ORDER BY student_no LIMIT 35",
                String.class, CLASS_NAME);
        for (String no : classmateNos) {
            Long sid = jdbcTemplate.queryForObject("SELECT id FROM student WHERE student_no = ?",
                    Long.class, no);
            enroll(sid, createdCourseIds.get(0));
            enroll(sid, createdCourseIds.get(1));
        }

        teacherASession = login(TEACHER_A_NO, "12345678a");
        studentSession = login(seedStudentNo, "12345678a");
    }

    @AfterEach
    void cleanup() {
        cleanLeftover();
        accountRepository.findByUsername(ADMIN_USERNAME).ifPresent(accountRepository::delete);
    }

    private void cleanLeftover() {
        List<Long> courseIds = courseRepository.findAll().stream()
                .filter(c -> List.of(COURSE_A_NO, COURSE_B_NO).contains(c.getCourseNo())
                        || SEMESTER.equals(c.getSemester()))
                .map(com.fjut.jw.course.internal.model.Course::getId)
                .toList();
        gradeClean(courseIds);
        enrollmentRepository.deleteAll(enrollmentRepository.findAll().stream()
                .filter(e -> e.getCourseId() != null && courseIds.contains(e.getCourseId()))
                .toList());
        scheduleRepository.findAll().stream()
                .filter(s -> s.getCourseId() != null && courseIds.contains(s.getCourseId()))
                .forEach(scheduleRepository::delete);
        courseIds.forEach(courseRepository::deleteById);
        semesterConfigRepository.deleteAll(semesterConfigRepository.findAll().stream()
                .filter(c -> SEMESTER.equals(c.getSemesterCode()))
                .toList());
        semesterRepository.findBySemesterCode(SEMESTER).ifPresent(semesterRepository::delete);
        createdCourseIds.clear();
        createdEnrollmentIds.clear();
    }

    private void gradeClean(List<Long> courseIds) {
        if (courseIds.isEmpty()) {
            return;
        }
        jdbcTemplate.update("DELETE FROM grade_change_log WHERE grade_id IN "
                + "(SELECT id FROM grade WHERE course_id IN (" + joinIds(courseIds) + "))");
        jdbcTemplate.update("DELETE FROM grade WHERE course_id IN (" + joinIds(courseIds) + ")");
    }

    private String joinIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.length() == 0 ? "0" : sb.toString();
    }

    /** 场景①~③:三视角课表在种子规模下 P95 ≤ 2s */
    @Test
    void timetable_views_p95_withinBudget() throws Exception {
        assertP95("学生课表", QUERY_P95_BUDGET_MS, () ->
                mockMvc.perform(get("/api/schedules/student").session(studentSession)
                                .param("semester", SEMESTER))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.entries.length()").value(2)));
        assertP95("班级课表", QUERY_P95_BUDGET_MS, () ->
                mockMvc.perform(get("/api/schedules/class").session(adminSession)
                                .param("className", CLASS_NAME).param("semester", SEMESTER))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.entries.length()").value(2)));
        assertP95("教师课表", QUERY_P95_BUDGET_MS, () ->
                mockMvc.perform(get("/api/schedules/teacher").session(teacherASession)
                                .param("semester", SEMESTER))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data.entries.length()").value(1)));
    }

    /** 场景④:空教室查询(638 场地全集减占用)P95 ≤ 2s */
    @Test
    void availableVenues_p95_withinBudget() throws Exception {
        assertP95("空教室查询", QUERY_P95_BUDGET_MS, () ->
                mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                                .param("semester", SEMESTER)
                                .param("dayOfWeek", "3")
                                .param("sectionStart", "1")
                                .param("sectionEnd", "2")
                                .param("weeks", "1-16")
                                .param("venueType", "TEACH"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0))
                        .andExpect(jsonPath("$.data").isNotEmpty()));
    }

    /** 场景⑤:点名册(种子班级 35 人名册富化)P95 ≤ 2s */
    @Test
    void teachingClassRoster_p95_withinBudget() throws Exception {
        long courseId = createdCourseIds.get(0);
        assertP95("点名册", QUERY_P95_BUDGET_MS, () ->
                mockMvc.perform(get("/api/teaching-classes/" + courseId + "/roster")
                                .session(teacherASession))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
    }

    /** 场景⑥:种子规模学生分页(12598 行库表)单页 ≤ 1s;管理员成绩分页同口径 */
    @Test
    void seedScalePagination_withinBudget() throws Exception {
        assertP95("学生分页", PAGE_BUDGET_MS, () ->
                mockMvc.perform(get("/api/students").session(adminSession)
                                .param("page", "1").param("size", "50"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
        assertP95("成绩分页", PAGE_BUDGET_MS, () ->
                mockMvc.perform(get("/api/grades").session(adminSession)
                                .param("page", "1").param("size", "50"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.code").value(0)));
    }

    // ---------- 计量与造数辅助 ----------

    private void assertP95(String label, long budgetMs, MeasuredCall call) throws Exception {
        List<Long> samples = new ArrayList<>(ROUNDS);
        for (int i = 0; i < ROUNDS; i++) {
            long begin = System.nanoTime();
            call.run();
            samples.add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - begin));
        }
        List<Long> sorted = samples.stream().sorted().toList();
        int p95Index = (int) Math.ceil(0.95 * sorted.size()) - 1;
        Long p95 = sorted.get(Math.max(p95Index, 0));
        System.out.printf("[LE07-PERF] %-6s samples=%s p95=%dms (budget=%dms)%n",
                label, sorted, p95, budgetMs);
        assertThat(p95).as("%s P95=%dms 超预算 %dms", label, p95, budgetMs).isLessThanOrEqualTo(budgetMs);
    }

    @FunctionalInterface
    private interface MeasuredCall {
        void run() throws Exception;
    }

    private void createSemesterMaster() {
        Semester semester = new Semester();
        semester.setSemesterCode(SEMESTER);
        semester.setName(SEMESTER + " LE07性能学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    private void createCourse(String courseNo, String name, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name
                                + "\",\"credits\":3.0,\"hours\":48,\"category\":\"必修\""
                                + ",\"semester\":\"" + SEMESTER + "\",\"capacity\":60"
                                + ",\"teacherId\":" + teacherId + "}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        createdCourseIds.add(Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id")));
    }

    private void createSchedule(long courseId, int day, int start, int end, String venueId)
            throws Exception {
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + ",\"dayOfWeek\":" + day
                                + ",\"sectionStart\":" + start + ",\"sectionEnd\":" + end
                                + ",\"weeks\":\"1-16\",\"venueId\":\"" + venueId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
    }

    private void enroll(long studentId, long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setStudentId(studentId);
        enrollment.setCourseId(courseId);
        enrollment.setStatus("已选");
        enrollment.setEnrollTime(LocalDateTime.now());
        createdEnrollmentIds.add(enrollmentRepository.save(enrollment).getId());
    }

    private void createAccount(String username, String password, Role role, Long refId) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
    }

    private MockHttpSession login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
