package com.fjut.jw;

import com.fjut.jw.enrollment.internal.repository.EnrollmentEventRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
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
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LE-04 性能与验收测试(角色 E):
 * 依据《学校教务管理系统需求分析报告》表 6-1 性能需求与表 8-2 非功能验收标准,
 * 执行代码随 mvnw test 持续回归,方案说明见 docs/性能与验收测试方案.md。
 * NFR-P-01:50 个并发用户,95% 的查询与保存请求响应时间 ≤ 2 秒;
 * NFR-P-02:单次选课提交 ≤ 3 秒(容量满快速失败由 D 的 EnrollmentConcurrencyTest 覆盖);
 * NFR-P-03:1 万条数据量下,分页查询单页返回 ≤ 1 秒;
 * NFR-P-04:单次 100 条成绩批量保存 ≤ 5 秒。
 * 数据约定:学号自动生成(S+学院号+专业号+入学年份+流水,按清理列表回收)、课程号 LF04Pxxx、教师工号自动生成(T+学院号+专业号+入职年份+流水,按清理列表回收)、管理员 admin_le04 为本测试专用段,前后置清理;
 * 走真实 HTTP 层(MockMvc 含过滤器链与事务)计量响应时间,经真实选课链路的并发选课同时回归 LE-01 事件链修复。
 */
@SpringBootTest(properties = {
        // 每个选课请求在事务提交后经 REQUIRES_NEW 消费事件需第二个连接,50 并发峰值需约 2 倍连接,
        // 默认 10 连接池会使并发线程集体等待 30s 连接超时(实测 60.2s 两轮超时),调大到并发的 2 倍
        "spring.datasource.hikari.maximum-pool-size=100"
})
@AutoConfigureMockMvc
class PerformanceAcceptanceTest {

    private static final String ADMIN_USERNAME = "admin_le04";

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
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private EnrollmentEventRepository eventRepository;

    @Autowired
    private com.fjut.jw.teacher.internal.repository.TeacherRepository teacherRepository;

    @Autowired
    private com.fjut.jw.student.internal.repository.StudentRepository studentRepository;

    /** 本类创建的教师生成工号(teacher_no 与关联账户 username),前后置清理 */
    private final List<String> createdTeacherNos = new ArrayList<>();

    /** 本类创建的学生 id 与生成学号(SQL 联查与前后置清理使用) */
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        // 管理员分页查询全量加载成绩表,先清扫可能遗留的孤儿 grade 行(GradeQueryTest 同款先例,
        // 孤儿行会使 StudentApi 逐条富化报"学生不存在"9000)
        jdbcTemplate.update(
                "DELETE g FROM grade g LEFT JOIN enrollment e ON g.enrollment_id = e.id WHERE e.id IS NULL");
        clearTestData();
        createAccount(ADMIN_USERNAME, "Passw0rd", Role.ADMIN);
        adminSession = login(ADMIN_USERNAME, "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        clearTestData();
        eventRepository.deleteAll();
    }

    /** 本测试专用数据段清理(表间无数据库外键):成绩/选课按学生 id 联删,再清学生、账户与课程 */
    private void clearTestData() {
        for (Long studentId : createdStudentIds) {
            jdbcTemplate.update("DELETE g FROM grade g "
                    + "JOIN enrollment e ON g.enrollment_id = e.id WHERE e.student_id = ?", studentId);
            jdbcTemplate.update("DELETE FROM enrollment WHERE student_id = ?", studentId);
        }
        createdStudentNos.forEach(no ->
                jdbcTemplate.update("DELETE FROM user_account WHERE username = ?", no));
        createdStudentIds.forEach(studentRepository::deleteById);
        jdbcTemplate.update("DELETE FROM course WHERE course_no LIKE 'LF04P%'");
        createdTeacherNos.forEach(no -> {
            jdbcTemplate.update("DELETE FROM teacher WHERE teacher_no = ?", no);
            jdbcTemplate.update("DELETE FROM user_account WHERE username = ?", no);
        });
        jdbcTemplate.update("DELETE FROM user_account WHERE username = ?", ADMIN_USERNAME);
        createdStudentIds.clear();
        createdStudentNos.clear();
        createdTeacherNos.clear();
    }

    /** 本类创建的学生 id 的 IN 子句串(SQL 联查限定本类造数) */
    private String studentIdCsv() {
        return createdStudentIds.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /**
     * NFR-P-01/P-02:50 个并发用户混合负载(可选课程查询、选课提交、我的成绩查询、个人档案),
     * 断言 95% 请求 ≤ 2 秒、最慢选课提交 ≤ 3 秒;并发选课全部成功且不超卖,
     * 事件同步初始化的待录入成绩 1:1 落库(LE-01 修复在并发下的回归)。
     */
    @Test
    void concurrent50Users_mixedLoad_nfrP01P02() throws Exception {
        long teacherId = createTeacher("性能压测教师甲");
        List<Long> courseIds = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            courseIds.add(createOpenCourse(String.format("LF04PA%02d", i), 60, teacherId));
        }
        int users = 50;
        List<MockHttpSession> sessions = new ArrayList<>();
        for (int i = 1; i <= users; i++) {
            String generatedNo = createStudent("并发学生" + i);
            sessions.add(login(generatedNo, generatedNo.substring(generatedNo.length() - 6)));
        }

        List<Long> queryDurations = Collections.synchronizedList(new ArrayList<>());
        List<Long> enrollDurations = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger enrollOk = new AtomicInteger();
        runConcurrently(users, (index, barrier) -> {
            barrier.await();
            MockHttpSession session = sessions.get(index);
            queryDurations.add(timedGet("/api/enrollments/available?page=1&size=10", session));
            long ms = timedEnroll(courseIds.get(index % courseIds.size()), session);
            enrollDurations.add(ms);
            enrollOk.incrementAndGet();
            queryDurations.add(timedGet("/api/grades/my", session));
            queryDurations.add(timedGet("/api/students/me", session));
        });

        // 50 人全部选课成功,每门课恰好 5 人选中(容量 60,不超卖)
        assertThat(enrollOk.get()).isEqualTo(users);
        for (Long courseId : courseIds) {
            assertThat(jdbcTemplate.queryForObject(
                    "SELECT selected_count FROM course WHERE id = ?", Integer.class, courseId))
                    .as("课程 %d 已选人数", courseId).isEqualTo(5);
        }
        // 真实选课链路同步初始化待录入成绩,并发下仍 1:1 落库(按本类创建的学生 id 联查)
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade g JOIN enrollment e ON g.enrollment_id = e.id "
                        + "WHERE e.student_id IN (" + studentIdCsv() + ")",
                Integer.class)).isEqualTo(users);

        // NFR-P-01:95% 的查询与保存请求 ≤ 2 秒(共 200 次请求)
        List<Long> all = new ArrayList<>(queryDurations);
        all.addAll(enrollDurations);
        Collections.sort(all);
        long p95 = all.get((int) Math.ceil(all.size() * 0.95) - 1);
        System.out.printf("[LE-04-P01] 50 并发混合负载 %d 次请求 P95=%dms 最慢=%dms 选课最慢=%dms%n",
                all.size(), p95, all.get(all.size() - 1), Collections.max(enrollDurations));
        assertThat(p95).as("50 并发混合负载 P95 响应时间(ms),共 %d 次请求", all.size())
                .isLessThanOrEqualTo(2000);
        // NFR-P-02:单次选课提交 ≤ 3 秒
        assertThat(Collections.max(enrollDurations)).as("最慢一次选课提交耗时(ms)")
                .isLessThanOrEqualTo(3000);
    }

    /**
     * NFR-P-03:1 万条数据量下分页查询单页返回 ≤ 1 秒。
     * 造数模拟首年规模(100 学生 × 100 门课 = 1 万条选课与待录入成绩),管理员组合查询分页连续取 5 页,
     * 另测按学期 + 班级的组合过滤页。
     */
    @Test
    void pagination10kRows_nfrP03() throws Exception {
        long teacherId = createTeacher("性能压测教师乙");
        for (int i = 1; i <= 100; i++) {
            createCourse(String.format("LF04PB%03d", i), 60, teacherId);
        }
        for (int i = 0; i < 100; i++) {
            createStudent("分页学生" + i);
        }
        jdbcTemplate.update("INSERT INTO enrollment (student_id, course_id, status) "
                + "SELECT s.id, c.id, '已选' FROM student s CROSS JOIN course c "
                + "WHERE s.id IN (" + studentIdCsv() + ") AND c.course_no LIKE 'LF04PB%'");
        jdbcTemplate.update("INSERT INTO grade (enrollment_id, student_id, course_id, status) "
                + "SELECT e.id, e.student_id, e.course_id, '待录入' FROM enrollment e "
                + "WHERE e.student_id IN (" + studentIdCsv() + ")");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM enrollment e WHERE e.student_id IN (" + studentIdCsv() + ")",
                Integer.class)).isEqualTo(10000);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade g JOIN enrollment e ON g.enrollment_id = e.id "
                        + "WHERE e.student_id IN (" + studentIdCsv() + ")",
                Integer.class)).isEqualTo(10000);

        for (int page = 1; page <= 5; page++) {
            long ms = timedGet("/api/grades?page=" + page + "&size=20", adminSession);
            System.out.printf("[LE-04-P03] 1 万条数据管理员成绩分页第 %d 页耗时 %dms%n", page, ms);
            assertThat(ms).as("1 万条数据管理员成绩分页第 %d 页耗时(ms)", page).isLessThanOrEqualTo(1000);
        }
        long filtered = timedGet("/api/grades", adminSession,
                "semester", "2026-2027-1", "className", "网工2401", "page", "1", "size", "20");
        System.out.printf("[LE-04-P03] 1 万条数据组合过滤分页耗时 %dms%n", filtered);
        assertThat(filtered).as("1 万条数据组合过滤分页耗时(ms)").isLessThanOrEqualTo(1000);
    }

    /**
     * NFR-P-04:单次 100 条成绩批量保存 ≤ 5 秒。
     * 教师从名单接口取 100 条记录(含乐观锁版本),单次批量保存恰达上限 100 条,
     * 校验整批落库且绩点换算无空值。
     */
    @Test
    void batchSave100Grades_nfrP04() throws Exception {
        long teacherId = createTeacher("性能压测教师丙");
        String teacherNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        MockHttpSession teacherSession = login(teacherNo, teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
        long courseId = createOpenCourse("LF04PC01", 120, teacherId);
        for (int i = 0; i < 100; i++) {
            createStudent("批量学生" + i);
        }
        jdbcTemplate.update("INSERT INTO enrollment (student_id, course_id, status) "
                + "SELECT s.id, c.id, '已选' FROM student s, course c "
                + "WHERE s.id IN (" + studentIdCsv() + ") AND c.course_no = 'LF04PC01'");
        jdbcTemplate.update("INSERT INTO grade (enrollment_id, student_id, course_id, status) "
                + "SELECT e.id, e.student_id, e.course_id, '待录入' FROM enrollment e "
                + "WHERE e.student_id IN (" + studentIdCsv() + ")");

        // 名单接口为分页接口,默认页大小 10,显式按 100 条取整页
        MvcResult roster = mockMvc.perform(get("/api/grades/course/" + courseId)
                        .param("page", "1").param("size", "100").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String rosterBody = roster.getResponse().getContentAsString();
        int count = JsonPath.read(rosterBody, "$.data.items.length()");
        assertThat(count).isEqualTo(100);
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                items.append(",");
            }
            String gradeId = JsonPath.read(rosterBody, "$.data.items[" + i + "].gradeId");
            String updatedAt = JsonPath.read(rosterBody, "$.data.items[" + i + "].updatedAt");
            int score = 60 + (i % 41);
            items.append("{\"gradeId\":\"").append(gradeId).append("\",\"score\":").append(score)
                    .append(",\"updatedAt\":\"").append(updatedAt).append("\"}");
        }

        long start = System.nanoTime();
        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[" + items + "]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(100));
        long cost = (System.nanoTime() - start) / 1_000_000;
        System.out.printf("[LE-04-P04] 100 条成绩批量保存耗时 %dms%n", cost);

        assertThat(cost).as("100 条成绩批量保存耗时(ms)").isLessThanOrEqualTo(5000);
        // 保存结果:整批已录入,绩点换算无空值;抽查 60 分 → 绩点 1.00(E-08 换算规则)
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade WHERE course_id = ? AND status = '已录入'", Integer.class, courseId))
                .isEqualTo(100);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM grade WHERE course_id = ? AND grade_point IS NULL", Integer.class, courseId))
                .isZero();
        String firstGradeId = JsonPath.read(rosterBody, "$.data.items[0].gradeId");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT grade_point FROM grade WHERE id = ?", BigDecimal.class, Long.parseLong(firstGradeId)))
                .isEqualByComparingTo("1.00");
    }

    /** 并发执行器:每个线程独立 session,全部就绪后同时放行(与 D 的 EnrollmentConcurrencyTest 同款) */
    private void runConcurrently(int threads, ConcurrentTask task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                try {
                    task.run(index, barrier);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }
        pool.shutdown();
        for (Future<?> future : futures) {
            future.get();
        }
    }

    interface ConcurrentTask {
        void run(int index, CyclicBarrier barrier) throws Exception;
    }

    private long timedGet(String url, MockHttpSession session, String... params) throws Exception {
        long start = System.nanoTime();
        MockHttpServletRequestBuilder request = get(url).session(session);
        for (int i = 0; i + 1 < params.length; i += 2) {
            request.param(params[i], params[i + 1]);
        }
        MvcResult result = mockMvc.perform(request).andReturn();
        long cost = (System.nanoTime() - start) / 1_000_000;
        assertOk(result, cost, "GET " + url);
        return cost;
    }

    private long timedEnroll(long courseId, MockHttpSession session) throws Exception {
        long start = System.nanoTime();
        MvcResult result = mockMvc.perform(post("/api/enrollments").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":\"" + courseId + "\"}")
                        .with(csrf().asHeader()))
                .andReturn();
        long cost = (System.nanoTime() - start) / 1_000_000;
        assertOk(result, cost, "POST /api/enrollments(course=" + courseId + ")");
        return cost;
    }

    /** 断言响应 200 且业务码 0,失败时打印完整响应体便于定位 */
    private void assertOk(MvcResult result, long cost, String label) throws Exception {
        String body = result.getResponse().getContentAsString();
        int status = result.getResponse().getStatus();
        Integer code = null;
        try {
            Object read = JsonPath.read(body, "$.code");
            if (read instanceof Number number) {
                code = number.intValue();
            }
        } catch (Exception ignored) {
        }
        if (status != 200 || code == null || code != 0) {
            System.err.println("[LE-04-DIAG] " + label + " status=" + status + " cost=" + cost + "ms body=" + body);
        }
        assertThat(status).as("%s HTTP 状态(cost=%dms)", label, cost).isEqualTo(200);
        assertThat(code).as("%s 业务码(cost=%dms body=%s)", label, cost, body).isEqualTo(0);
    }

    private void createAccount(String username, String password, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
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
        long id = Long.parseLong(JsonPath.read(result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于清理
        createdTeacherNos.add(teacherRepository.findById(id).orElseThrow().getTeacherNo());
        return id;
    }

    private long createCourse(String courseNo, int capacity, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"性能压测课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
                                + ",\"capacity\":" + capacity + ",\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(JsonPath.read(result.getResponse().getContentAsString(), "$.data.id"));
    }

    private long createOpenCourse(String courseNo, int capacity, long teacherId) throws Exception {
        long id = createCourse(courseNo, capacity, teacherId);
        mockMvc.perform(patch("/api/courses/" + id + "/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"开放选课\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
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
        long id = Long.parseLong(JsonPath.read(result.getResponse().getContentAsString(), "$.data.id"));
        createdStudentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        createdStudentNos.add(generatedNo);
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
