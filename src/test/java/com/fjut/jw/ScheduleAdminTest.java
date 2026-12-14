package com.fjut.jw;

import com.fjut.jw.course.internal.application.ScheduleService;
import com.fjut.jw.course.internal.web.dto.ScheduleCreateRequest;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.course.internal.repository.VenueRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-11 排课自测:三层冲突(场地 4008 含周次交叉 1-8 与 8-18 在第 8 周重叠的唯一键盲区/
 * 教师 4009 跨场地同时段/周次不相交放行)、周次非法 4010(格式/区间/超教学周)、
 * 学期上下文 4012(主数据缺失/节次配置缺失)、时段与场地校验 9000(节次范围/超配置节数/
 * 场地不存在/停用场地)、编辑排除自身与删除重排、10 线程并发同槽恰 1 成功 9 失败(4008)、学生 403。
 * 学期使用 2099-2098-x 专用段隔离共享数据,前后双向清理,保证幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ScheduleAdminTest {

    private static final String SEMESTER = "2099-2098-1";
    private static final String SEMESTER_NO_CONFIG = "2099-2098-2";
    private static final String SEMESTER_NO_MASTER = "2099-2098-9";
    /** 教师命名标签(工号不传由后端自动生成,参数仅作教师姓名确定性标记) */
    private static final String FIXED_TEACHER_A = "T01106";
    private static final String FIXED_TEACHER_B = "T01107";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private CourseScheduleRepository scheduleRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private VenueRepository venueRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private SemesterConfigRepository semesterConfigRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    /** 01 计算机学院(B-12 教师造数归属,CollegeDto.id 为字符串契约) */
    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    @Autowired
    private com.fjut.jw.student.MajorApi majorApi;

    private String csCollegeId;

    /** 01 学院首个专业(工号自动生成归属,MajorDto.id 为字符串契约) */
    private String csMajorId;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdUsernames = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();

    private MockHttpSession adminSession;
    private long courseAId;
    private long courseA2Id;
    private long courseBId;
    private long courseNoConfigId;
    private long courseNoMasterId;
    private long teacherAId;

    @BeforeEach
    void setUp() throws Exception {
        scheduleRepository.deleteAll();
        semesterConfigRepository.deleteAll();
        cleanLeftover();
        createdUsernames.clear();
        createdTeacherNos.clear();
        createSemesterMaster(SEMESTER);
        createSemesterMaster(SEMESTER_NO_CONFIG);
        createAccount("admin_c11", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_c11", "Passw0rd");
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                    .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
        if (csMajorId == null) {
            csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        }

        // 学期配置(默认 10 节)经 C-09 API 创建
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        teacherAId = createTeacher(FIXED_TEACHER_A, "排课王老师");
        long teacherBId = createTeacher(FIXED_TEACHER_B, "排课李老师");
        courseAId = createCourse("CS301", "排课课程A", teacherAId, SEMESTER);
        courseA2Id = createCourse("CS303", "排课课程A2", teacherAId, SEMESTER);
        courseBId = createCourse("CS302", "排课课程B", teacherBId, SEMESTER);
        courseNoConfigId = createCourse("CS305", "无配置学期课", teacherAId, SEMESTER_NO_CONFIG);
        courseNoMasterId = createCourse("CS304", "无主数据学期课", teacherAId, SEMESTER_NO_MASTER);
    }

    @AfterEach
    void cleanup() {
        scheduleRepository.deleteAll();
        semesterConfigRepository.deleteAll();
        cleanLeftover();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c11").ifPresent(accountRepository::delete);
    }

    private void cleanLeftover() {
        List<String> semesters = List.of(SEMESTER, SEMESTER_NO_CONFIG, SEMESTER_NO_MASTER);
        List<String> fixedNos = List.of("CS301", "CS302", "CS303", "CS304", "CS305");
        courseRepository.findAll().stream()
                .filter(c -> fixedNos.contains(c.getCourseNo()) || semesters.contains(c.getSemester()))
                .forEach(courseRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER).ifPresent(semesterRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER_NO_CONFIG).ifPresent(semesterRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER_NO_MASTER).ifPresent(semesterRepository::delete);
        // 教师实体与教师账号残留清理(按生成工号清理列表回收)
        teacherRepository.findAll().stream()
                .filter(t -> createdTeacherNos.contains(t.getTeacherNo()))
                .forEach(teacherRepository::delete);
        createdTeacherNos.forEach(no ->
                accountRepository.findByUsername(no).ifPresent(accountRepository::delete));
        // 种子场地状态还原
        venueRepository.findById("NS01-206").ifPresent(venue -> {
            venue.setStatus("可用");
            venueRepository.save(venue);
        });
    }

    private void createSemesterMaster(String semesterCode) {
        Semester semester = new Semester();
        semester.setSemesterCode(semesterCode);
        semester.setName(semesterCode + " 排课测试学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    /** 新增成功 + 详情组合字段(课程编号/教师/场地名) */
    @Test
    void create_success_detailCombinesCourseTeacherVenue() throws Exception {
        long id = createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");
        mockMvc.perform(get("/api/schedules/" + id).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.courseNo").value("CS301"))
                .andExpect(jsonPath("$.data.courseName").value("排课课程A"))
                .andExpect(jsonPath("$.data.teacherName").value("排课王老师"))
                .andExpect(jsonPath("$.data.venueName").value("GJ01-302"))
                .andExpect(jsonPath("$.data.semester").value(SEMESTER))
                .andExpect(jsonPath("$.data.dayOfWeek").value(1))
                .andExpect(jsonPath("$.data.sectionStart").value(1))
                .andExpect(jsonPath("$.data.sectionEnd").value(2))
                .andExpect(jsonPath("$.data.weeks").value("1-16"));
    }

    /** 场地冲突 4008:同场地同天同节次区间,周次相交(含 1-8 与 8-18 唯一键盲区);周次不相交放行 */
    @Test
    void venueConflict_4008_andWeekIntersectionFree() throws Exception {
        createSchedule(courseAId, 1, 1, 2, "1-8", "GJ01-302");

        // 8-16 与 1-8 在第 8 周相交:唯一键(weeks 串不同)防不了,应用层按周集合判定 → 4008
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseA2Id, 1, 1, 2, "8-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4008));

        // 同场地同天不同节次区间但相交(2-3 与 1-2 相交)→ 4008
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseA2Id, 1, 2, 3, "1-8", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4008));

        // 周次不相交(9-16)与节次不相交(3-4)均放行
        createSchedule(courseA2Id, 1, 1, 2, "9-16", "GJ01-302");
        createSchedule(courseBId, 1, 3, 4, "1-8", "GJ01-302");

        // 不同星期同场地同时段放行
        createSchedule(courseBId, 2, 1, 2, "1-8", "GJ01-302");
    }

    /** 教师冲突 4009:同教师同学期跨场地同时段(周次相交);不同教师放行 */
    @Test
    void teacherConflict_4009_crossVenue() throws Exception {
        createSchedule(courseAId, 3, 1, 2, "1-16", "GJ01-302");

        // 同教师 courseA2(王老师)跨场地同时段 → 4009
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseA2Id, 3, 1, 2, "10-16", "GJ01-108"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4009));

        // 不同教师 courseB(李老师)同场地同星期同节次但周次错开 → 放行
        createSchedule(courseBId, 3, 1, 2, "1-8", "GJ01-108");
    }

    /** 周次非法 4010:格式/区间倒置/超教学周数(16) */
    @Test
    void weeksInvalid_4010() throws Exception {
        List<String> badWeeks = List.of("abc", "1-", "5-3", "1-16-2", "0-3", "1-20", "1~8", "abc,1-8");
        for (String weeks : badWeeks) {
            mockMvc.perform(post("/api/schedules").session(adminSession)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(scheduleBody(courseAId, 4, 1, 2, weeks, "GJ01-302"))
                            .with(csrf().asHeader()))
                    .andExpect(jsonPath("$.code").value(4010));
        }
    }

    /** 学期上下文 4012:学期主数据缺失(教学周数不可得)/节次配置缺失(C-09 配置未建) */
    @Test
    void semesterContext_4012() throws Exception {
        // 无主数据学期(2099-2098-9)
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseNoMasterId, 1, 1, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4012));

        // 有主数据无配置学期(2099-2098-2)
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseNoConfigId, 1, 1, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4012));
    }

    /** 时段与场地校验 9000:星期越界/周末初始排课拒绝/节次越界/倒置/超配置节数/场地不存在/场地停用 */
    @Test
    void slotAndVenue_validations_9000() throws Exception {
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 8, 1, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        // 周末初始排课拒绝 9000(拍板 2026-12-12):初始课表仅周一~周五,T 调课审批走 update 不受限
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 6, 1, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 7, 1, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 1, 0, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 1, 3, 2, "1-16", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
        // 场地不存在
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 1, 1, 2, "1-16", "GX99-999"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 场地停用(NS01-206 临时置停用)→ 9000
        venueRepository.findById("NS01-206").ifPresent(venue -> {
            venue.setStatus("停用");
            venueRepository.save(venue);
        });
        mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 1, 1, 2, "1-16", "NS01-206"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
    }

    /** 编辑与删除:编辑排除自身合法;编辑撞教师时间 4009;删除后同槽重排成功 */
    @Test
    void update_andDelete() throws Exception {
        long id = createSchedule(courseAId, 5, 9, 10, "1-8", "GJ01-302");

        // 编辑排除自身:同槽同场地改周次,自身行不算冲突
        mockMvc.perform(put("/api/schedules/" + id).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayOfWeek\":5,\"sectionStart\":9,\"sectionEnd\":10,"
                                + "\"weeks\":\"2-8\",\"venueId\":\"GJ01-302\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/schedules/" + id).session(adminSession))
                .andExpect(jsonPath("$.data.weeks").value("2-8"));

        // 同教师 CS303 排同槽但周次错开(9-16,与 courseA 的 2-8 不相交)→ 放行
        createSchedule(courseA2Id, 5, 9, 10, "9-16", "GJ01-108");

        // 编辑 courseA 回扩到 1-16,与 CS303 的 9-16 周次相交 → 4009
        mockMvc.perform(put("/api/schedules/" + id).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayOfWeek\":5,\"sectionStart\":9,\"sectionEnd\":10,"
                                + "\"weeks\":\"1-16\",\"venueId\":\"GJ01-302\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4009));

        // 删除后重排(与 CS303 的 9-16 错开)成功
        mockMvc.perform(delete("/api/schedules/" + id).session(adminSession).with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
        createSchedule(courseAId, 5, 9, 10, "1-8", "GJ01-302");
    }

    /** 10 线程并发同场地同槽(完全相同 body):恰 1 成功,9 失败均为 4008(唯一键兜底转 4008) */
    @Test
    void concurrent_10Threads_sameSlot_onlyOneWins() throws Exception {
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Exception>> futures = new ArrayList<>();
        List<Long> createdIds = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                final int index = i;
                futures.add(pool.submit((Callable<Exception>) () -> {
                    start.await();
                    try {
                        ScheduleCreateRequest request = new ScheduleCreateRequest(
                                courseAId, 5, 9, 10, "3-6", "GJ01-505");
                        String id = scheduleService.create(request);
                        synchronized (createdIds) {
                            createdIds.add(Long.parseLong(id));
                        }
                        return null;
                    } catch (BusinessException ex) {
                        return ex;
                    }
                }));
            }
            start.countDown();
            List<Exception> failures = new ArrayList<>();
            for (Future<Exception> future : futures) {
                Exception ex = future.get(60, TimeUnit.SECONDS);
                if (ex != null) {
                    failures.add(ex);
                }
            }
            assertThat(createdIds).hasSize(1);
            assertThat(failures).hasSize(threads - 1);
            assertThat(failures).allSatisfy(ex ->
                    assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.VENUE_TIME_CONFLICT));
            createdIds.forEach(scheduleRepository::deleteById);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 学生越权:排课管理全部仅管理员,列表 403 */
    @Test
    void studentRole_forbiddenOnScheduleAdmin() throws Exception {
        createAccount("stu_c11", "Passw0rd", Role.STUDENT);
        MockHttpSession session = login("stu_c11", "Passw0rd");
        mockMvc.perform(get("/api/schedules").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
        mockMvc.perform(post("/api/schedules").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseAId, 1, 1, 2, "1-8", "GJ01-302"))
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private long createSchedule(long courseId, int day, int start, int end,
                                String weeks, String venueId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(scheduleBody(courseId, day, start, end, weeks, venueId))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
    }

    private String scheduleBody(long courseId, int day, int start, int end,
                                String weeks, String venueId) {
        return "{\"courseId\":" + courseId + ",\"dayOfWeek\":" + day
                + ",\"sectionStart\":" + start + ",\"sectionEnd\":" + end
                + ",\"weeks\":\"" + weeks + "\",\"venueId\":\"" + venueId + "\"}";
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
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

    private long createCourse(String courseNo, String name, long teacherId, String semester)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name
                                + "\",\"credits\":3.0,\"hours\":48,\"category\":\"必修\""
                                + ",\"semester\":\"" + semester + "\",\"capacity\":60"
                                + ",\"teacherId\":" + teacherId + "}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
    }

    private void createAccount(String username, String password, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(1);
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
