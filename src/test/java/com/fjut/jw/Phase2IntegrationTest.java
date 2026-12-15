package com.fjut.jw;

import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.VenueBooking;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
import com.fjut.jw.student.internal.repository.StudentRepository;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LE-06 二期集成测试(角色 E):申请→审核→副作用跨模块链路 E2E,走 MockMvc 真实 API。
 * 场景:①X 新开课通过后 K 规则建课草稿落库;②T 调课通过后排课行变更且学生课表即时反映;
 * ③纯停课通过后排课行物理删除、学生课表即时消失(课表与选课一致性验收口径);
 * ④Y 场地预约写占用账本→同槽二次预约副作用冲突 7005 回滚→C 撤销置 CANCELLED(仅原申请人可撤);
 * ⑤调课副作用三层冲突 4008 →审核整体回滚 7005、申请保持待审核、排课行不变(无悬空态防护);
 * ⑥R 成绩返回通过后 published_at 清空、学生查询即时不可见。
 * 隔离段:学期 2099-2096-x / 学号 2099300xx / 教师工号自动生成(按清理列表回收) / 课程 LE6xx / 用户名 le6_*,幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class Phase2IntegrationTest {

    /** 发布 fail-closed(E-05):测试学期录入期窗口经 DynamicPropertySource 覆盖当前时间 */
    @org.springframework.test.context.DynamicPropertySource
    static void gradeEntryPeriod(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("jw.grade.entry-periods.[" + SEMESTER + "].start",
                () -> "2026-01-01 00:00:00");
        registry.add("jw.grade.entry-periods.[" + SEMESTER + "].end",
                () -> "2099-01-01 00:00:00");
    }

    private static final String SEMESTER = "2099-2096-1";
    private static final String STU_A_NO = "209930001";
    private static final String TEACHER_A = "T01131";
    private static final String TEACHER_B = "T01132";
    private static final String COURSE_A_NO = "LE601";
    private static final String COURSE_B_NO = "LE602";
    private static final String MAJOR_NO = "0101";
    private static final String VENUE_MAIN = "GJ01-302";
    private static final String VENUE_ALT = "GJ01-108";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ApplicationRepository applicationRepository;
    @Autowired
    private VenueBookingRepository venueBookingRepository;
    @Autowired
    private CourseRepository courseRepository;
    @Autowired
    private CourseScheduleRepository scheduleRepository;
    @Autowired
    private GradeRepository gradeRepository;
    @Autowired
    private EnrollmentRepository enrollmentRepository;
    @Autowired
    private StudentRepository studentRepository;
    @Autowired
    private TeacherRepository teacherRepository;
    @Autowired
    private SemesterRepository semesterRepository;
    @Autowired
    private com.fjut.jw.course.internal.repository.SemesterConfigRepository semesterConfigRepository;
    @Autowired
    private UserAccountRepository accountRepository;
    @Autowired
    private CollegeApi collegeApi;
    @Autowired
    private com.fjut.jw.student.MajorApi majorApi;

    private MockHttpSession adminSession;
    private MockHttpSession teacherASession;
    private MockHttpSession teacherBSession;
    private MockHttpSession studentASession;
    private long college01Id;
    /** 01 学院首个专业(工号自动生成归属,MajorDto.id 为字符串契约) */
    private String csMajorId;
    /** 本类生成工号前缀(T+01+首专业号+2026),孤儿残留清理用 */
    private String generatedNoPrefix;
    private long teacherAId;
    private long teacherBId;
    private long studentAId;
    private final List<String> createdAppIds = new ArrayList<>();
    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftover();
        createSemesterMaster();
        createAccount("le6_admin", "Passw0rd", Role.ADMIN, null);
        adminSession = login("le6_admin", "Passw0rd");
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));
        college01Id = Long.parseLong(collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo()))
                .findFirst().orElseThrow().id());
        csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        teacherAId = createTeacher(TEACHER_A, "集成王老师");
        teacherBId = createTeacher(TEACHER_B, "集成李老师");
        studentAId = createStudent();
        String teacherANo = teacherRepository.findById(teacherAId).orElseThrow().getTeacherNo();
        String teacherBNo = teacherRepository.findById(teacherBId).orElseThrow().getTeacherNo();
        teacherASession = login(teacherANo, teacherANo.substring(Math.max(0, teacherANo.length() - 6)));
        teacherBSession = login(teacherBNo, teacherBNo.substring(Math.max(0, teacherBNo.length() - 6)));
        studentASession = login(STU_A_NO, "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        cleanLeftover();
        accountRepository.findByUsername("le6_admin").ifPresent(accountRepository::delete);
    }

    /** 场景①:X 新开课 → 管理员通过 → 同事务 K 规则建课草稿落库 */
    @Test
    void xNewCourse_approved_createsCourseDraft() throws Exception {
        String appId = submit(teacherASession, "X", "{\"courseName\":\"集成新增课程X\""
                + ",\"natureCode\":\"必修\",\"hours\":48,\"credits\":3.0,\"capacity\":50"
                + ",\"majors\":[\"" + MAJOR_NO + "\"],\"semester\":\"" + SEMESTER + "\",\"reason\":\"跨模块链路集成测试\"}");
        review(adminSession, appId, "APPROVE", 0);

        Application application = applicationRepository.findById(appId).orElseThrow();
        assertThat(application.getStatus()).isEqualTo("APPROVED");

        List<com.fjut.jw.course.internal.model.Course> drafts = courseRepository.findAll().stream()
                .filter(c -> "集成新增课程X".equals(c.getName()) && SEMESTER.equals(c.getSemester()))
                .toList();
        assertThat(drafts).hasSize(1);
        assertThat(drafts.get(0).getCourseNo()).startsWith("K");
        createdCourseIds.add(drafts.get(0).getId());
    }

    /** 场景②:T 调课 → 通过 → 排课行变更且学生课表即时反映新时间槽 */
    @Test
    void rescheduleApproved_movesTimetable() throws Exception {
        long courseId = createCourse(COURSE_A_NO, "集成调课课程A", teacherAId);
        String scheduleId = createSchedule(courseId, 1, 1, 2, VENUE_MAIN);
        enroll(studentAId, courseId);

        String payload = "{\"teachingClassId\":" + courseId
                + ",\"original\":{\"scheduleId\":" + scheduleId + ",\"weekday\":1,\"startPeriod\":1,\"weeks\":\"1-16\"}"
                + ",\"replacement\":{\"weekday\":4,\"startPeriod\":3,\"endPeriod\":4"
                + ",\"weeks\":\"1-16\",\"venueId\":\"" + VENUE_ALT + "\"}"
                + ",\"reason\":\"跨模块调课集成测试\"}";
        String appId = submit(teacherASession, "T", payload);
        review(adminSession, appId, "APPROVE", 0);

        var schedule = scheduleRepository.findById(Long.parseLong(scheduleId)).orElseThrow();
        assertThat(schedule.getDayOfWeek()).isEqualTo(4);
        assertThat(schedule.getVenueId()).isEqualTo(VENUE_ALT);

        mockMvc.perform(get("/api/schedules/student").session(studentASession)
                        .param("semester", SEMESTER))
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.entries.length()").value(1))
                .andExpect(jsonPath("$.data.entries[0].courseNo").value(COURSE_A_NO))
                .andExpect(jsonPath("$.data.entries[0].venueId").value(VENUE_ALT));
    }

    /** 场景③:纯停课(replacement=null) → 通过 → 排课行物理删除、学生课表即时消失 */
    @Test
    void stopClassApproved_disappearsFromTimetable() throws Exception {
        long courseId = createCourse(COURSE_A_NO, "集成停课课程A", teacherAId);
        String scheduleId = createSchedule(courseId, 2, 3, 4, VENUE_MAIN);
        enroll(studentAId, courseId);

        String payload = "{\"teachingClassId\":" + courseId
                + ",\"original\":{\"scheduleId\":" + scheduleId + ",\"weekday\":2,\"startPeriod\":3,\"weeks\":\"1-16\"}"
                + ",\"replacement\":null,\"reason\":\"跨模块停课集成测试\"}";
        String appId = submit(teacherASession, "T", payload);
        review(adminSession, appId, "APPROVE", 0);

        assertThat(scheduleRepository.findById(Long.parseLong(scheduleId))).isEmpty();
        mockMvc.perform(get("/api/schedules/student").session(studentASession)
                        .param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.entries.length()").value(0));
    }

    /** 场景④:Y 场地预约写占用账本 → 同槽二次预约副作用冲突 7005 → C 撤销(他人撤被拒) */
    @Test
    void venueBooking_conflict_thenCancel() throws Exception {
        String bookingId = submit(teacherASession, "Y", "{\"venueId\":\"" + VENUE_ALT + "\""
                + ",\"bookDate\":\"2099-09-10\",\"startPeriod\":5,\"endPeriod\":6"
                + ",\"reason\":\"集成测试场地预约\"}");
        review(adminSession, bookingId, "APPROVE", 0);
        Long bookingPk = venueBookingRepository.findAll().stream()
                .filter(b -> createdAppIds.contains(b.getAppId()) && "ACTIVE".equals(b.getStatus()))
                .findFirst().orElseThrow().getBookingId();

        // 教师B 同场地同日相交集次预约:提交通过(提交侧不终检),审核副作用当日相交终检失败 7005
        String conflictId = submit(teacherBSession, "Y", "{\"venueId\":\"" + VENUE_ALT + "\""
                + ",\"bookDate\":\"2099-09-10\",\"startPeriod\":6,\"endPeriod\":7"
                + ",\"reason\":\"集成测试冲突预约\"}");
        review(adminSession, conflictId, "APPROVE", 7005);
        assertThat(applicationRepository.findById(conflictId).orElseThrow().getStatus())
                .isEqualTo("PENDING");

        // 教师B 撤教师A 的占用:提交侧归属校验拒绝
        mockMvc.perform(post("/api/applications").session(teacherBSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"C\",\"payload\":{\"bookingId\":" + bookingPk + "}}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(7002));

        // 原申请人撤销 → 通过 → CANCELLED
        String cancelId = submit(teacherASession, "C", "{\"bookingId\":" + bookingPk + "}");
        review(adminSession, cancelId, "APPROVE", 0);
        assertThat(venueBookingRepository.findById(bookingPk).orElseThrow().getStatus())
                .isEqualTo("CANCELLED");
    }

    /** 场景⑤:调课副作用与既有排课场地冲突 → 审核整体回滚 7005、申请保持待审核、排课行不变 */
    @Test
    void sideEffectConflict_rollsBackApplication() throws Exception {
        long courseAId = createCourse(COURSE_A_NO, "集成冲突课程A", teacherAId);
        long courseBId = createCourse(COURSE_B_NO, "集成冲突课程B", teacherBId);
        createSchedule(courseAId, 1, 1, 2, VENUE_MAIN);
        String scheduleB = createSchedule(courseBId, 2, 3, 4, VENUE_ALT);

        String payload = "{\"teachingClassId\":" + courseBId
                + ",\"original\":{\"scheduleId\":" + scheduleB + ",\"weekday\":2,\"startPeriod\":3,\"weeks\":\"1-16\"}"
                + ",\"replacement\":{\"weekday\":1,\"startPeriod\":1,\"endPeriod\":2"
                + ",\"weeks\":\"1-16\",\"venueId\":\"" + VENUE_MAIN + "\"}"
                + ",\"reason\":\"调向已占用场地的冲突调课\"}";
        String appId = submit(teacherBSession, "T", payload);
        review(adminSession, appId, "APPROVE", 7005);

        Application application = applicationRepository.findById(appId).orElseThrow();
        assertThat(application.getStatus()).isEqualTo("PENDING");
        var untouched = scheduleRepository.findById(Long.parseLong(scheduleB)).orElseThrow();
        assertThat(untouched.getDayOfWeek()).isEqualTo(2);
        assertThat(untouched.getVenueId()).isEqualTo(VENUE_ALT);
    }

    /** 场景⑥:R 成绩返回 → 通过 → published_at 清空、留痕、学生查询即时不可见 */
    @Test
    void gradeReturnApproved_clearsPublished() throws Exception {
        long courseId = createCourse(COURSE_A_NO, "集成成绩返回课程A", teacherAId);
        enroll(studentAId, courseId);
        MvcResult roster = mockMvc.perform(get("/api/grades/course/" + courseId)
                        .session(teacherASession))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String gradeId = com.jayway.jsonpath.JsonPath.read(
                roster.getResponse().getContentAsString(), "$.data.items[0].gradeId");
        // updated_at 由数据库默认值维护(insertable=false),新建行 roster 响应里为 null;
        // 重新查询读到数据库 CURRENT_TIMESTAMP 默认值后再传,乐观锁版本比对才有值可依
        Grade fresh = gradeRepository.findById(Long.parseLong(gradeId)).orElseThrow();
        assertThat(fresh.getUpdatedAt()).isNotNull();
        // 全局 Jackson 约定 LocalDateTime 为 yyyy-MM-dd HH:mm:ss(LA-01),须按此格式回传
        String updatedAt = fresh.getUpdatedAt().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherASession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + gradeId
                                + "\",\"score\":88.5,\"updatedAt\":\"" + updatedAt + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(post("/api/grades/course/" + courseId + "/publish")
                        .session(teacherASession)
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        String appId = submit(teacherASession, "R", "{\"teachingClassId\":" + courseId
                + ",\"reason\":\"集成测试成绩返回教师修改\"}");
        review(adminSession, appId, "APPROVE", 0);

        List<Grade> grades = gradeRepository.findByCourseId(courseId);
        assertThat(grades).isNotEmpty();
        assertThat(grades).allMatch(g -> g.getPublishedAt() == null);
        assertThat(grades.get(0).getScore()).isEqualByComparingTo("88.5");
        mockMvc.perform(get("/api/grades/my").session(studentASession))
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    // ---------- 造数与辅助 ----------

    private void cleanLeftover() {
        if (generatedNoPrefix == null) {
            generatedNoPrefix = "T01" + majorApi.listByCollegeNo("01").stream()
                    .findFirst().orElseThrow().majorNo() + "2026";
        }
        // 申请与占用账本:按测试教师精确清理(共享库禁全表删;applicant_id 即教师工号)
        List<String> applicantNos = createdTeacherNos;
        List<String> appIds = applicationRepository.findAll().stream()
                .filter(a -> applicantNos.contains(a.getApplicantId()))
                .map(Application::getAppId)
                .toList();
        if (!appIds.isEmpty()) {
            venueBookingRepository.deleteAll(venueBookingRepository.findAll().stream()
                    .filter(b -> appIds.contains(b.getAppId()))
                    .toList());
            applicationRepository.deleteAll(applicationRepository.findAll().stream()
                    .filter(a -> applicantNos.contains(a.getApplicantId()))
                    .toList());
        }
        scheduleRepository.findAll().stream()
                .filter(s -> List.of(COURSE_A_NO, COURSE_B_NO).contains(
                        courseRepository.findById(s.getCourseId())
                                .map(c -> c.getCourseNo()).orElse(""))
                        || SEMESTER.equals(courseRepository.findById(s.getCourseId())
                                .map(com.fjut.jw.course.internal.model.Course::getSemester).orElse("")))
                .forEach(scheduleRepository::delete);
        gradeRepository.deleteAll(gradeRepository.findAll().stream()
                .filter(g -> g.getCourseId() != null && createdCourseIds.contains(g.getCourseId()))
                .toList());
        createdEnrollmentIds.forEach(id -> enrollmentRepository.findById(id)
                .ifPresent(enrollmentRepository::delete));
        courseRepository.findAll().stream()
                .filter(c -> List.of(COURSE_A_NO, COURSE_B_NO).contains(c.getCourseNo())
                        || SEMESTER.equals(c.getSemester()))
                .forEach(courseRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER).ifPresent(semesterRepository::delete);
        semesterConfigRepository.deleteAll(semesterConfigRepository.findAll().stream()
                .filter(c -> SEMESTER.equals(c.getSemesterCode()))
                .toList());
        studentRepository.findAll().stream()
                .filter(s -> STU_A_NO.equals(s.getStudentNo()))
                .forEach(studentRepository::delete);
        // 生成工号孤儿清理:异常中断残留的 teacher 行与关联账户按前缀回收,保证幂等可重跑
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(generatedNoPrefix))
                .forEach(teacherRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(generatedNoPrefix))
                .forEach(accountRepository::delete);
        teacherRepository.findAll().stream()
                .filter(t -> createdTeacherNos.contains(t.getTeacherNo()))
                .forEach(teacherRepository::delete);
        List.of(STU_A_NO, "le6_admin").forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        createdTeacherNos.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        createdAppIds.clear();
        createdCourseIds.clear();
        createdEnrollmentIds.clear();
        createdTeacherNos.clear();
    }

    private void createSemesterMaster() {
        Semester semester = new Semester();
        semester.setSemesterCode(SEMESTER);
        semester.setName(SEMESTER + " 集成测试学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name
                                + "\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":" + csMajorId + ",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        createdTeacherNos.add(teacherRepository.findById(id).orElseThrow().getTeacherNo());
        return id;
    }

    private long createStudent() {
        Student student = new Student();
        student.setStudentNo(STU_A_NO);
        student.setName("集成测试生");
        student.setGender("男");
        student.setClassName("网络工程2401");
        student.setMajor("网络工程");
        student.setGradeYear(2099);
        student.setStatus("在读");
        student.setEnrollDate(LocalDate.of(2099, 9, 1));
        Long id = studentRepository.save(student).getId();
        createAccount(STU_A_NO, "Passw0rd", Role.STUDENT, id);
        return id;
    }

    private long createCourse(String courseNo, String name, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"" + name
                                + "\",\"credits\":3.0,\"hours\":48,\"category\":\"必修\""
                                + ",\"semester\":\"" + SEMESTER + "\",\"capacity\":60"
                                + ",\"teacherId\":" + teacherId + "}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        return id;
    }

    private String createSchedule(long courseId, int day, int start, int end, String venueId)
            throws Exception {
        MvcResult result = mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + ",\"dayOfWeek\":" + day
                                + ",\"sectionStart\":" + start + ",\"sectionEnd\":" + end
                                + ",\"weeks\":\"1-16\",\"venueId\":\"" + venueId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id");
    }

    private void enroll(long studentId, long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setStudentId(studentId);
        enrollment.setCourseId(courseId);
        enrollment.setStatus("已选");
        enrollment.setEnrollTime(LocalDateTime.now());
        Long id = enrollmentRepository.save(enrollment).getId();
        createdEnrollmentIds.add(id);
        // 直插 enrollment 不经选课事件链,待录入成绩行需同步补建(正常链路由 GradeEventConsumer 创建)
        Grade grade = new Grade();
        grade.setEnrollmentId(id);
        grade.setCourseId(courseId);
        grade.setStudentId(studentId);
        grade.setStatus("待录入");
        gradeRepository.save(grade);
    }

    private String submit(MockHttpSession session, String type, String payload) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/applications").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"" + type + "\",\"payload\":" + payload + "}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String appId = com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.appId");
        createdAppIds.add(appId);
        return appId;
    }

    private void review(MockHttpSession session, String appId, String action, int expectedCode)
            throws Exception {
        mockMvc.perform(post("/api/applications/" + appId + "/review").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"" + action + "\",\"reason\":\"LE-06 集成审核\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(expectedCode));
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

    private void createAccount(String username, String password, Role role, Long refId) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
    }
}
