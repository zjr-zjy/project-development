package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.ports.SchedulePort;
import com.fjut.jw.shared.ports.ScheduleSlotDto;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.StudentRepository;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-12 三视角课表自测:学生课表=本人有效选课→教学班→排课(退课即时消失,验收口径)/
 * 管理员按学号代查;教师课表=任教教学班;班级课表=班级学生有效选课并集去重;
 * 节次时间映射(C-09 默认 10 节)随课表返回;学期上下文缺失 4012;越权 403;
 * SchedulePort(occupy/reschedule/release)复用 C-11 三层冲突校验,同槽占用 4008 抛给申请流程。
 * 学期 2099-2098-x 专用段隔离,前后双向清理,幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ScheduleTimetableTest {

    private static final String SEMESTER = "2099-2098-1";
    private static final String SEMESTER_NO_CONFIG = "2099-2098-2";
    private static final String CLASS_NAME = "网络工程2301";
    private static final String STU_A_NO = "209910001";
    private static final String STU_B_NO = "209910002";
    private static final String TEACHER_A = "T01121";
    private static final String TEACHER_B = "T01122";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SchedulePort schedulePort;

    @Autowired
    private CourseScheduleRepository scheduleRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private SemesterConfigRepository semesterConfigRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    @Autowired
    private com.fjut.jw.student.MajorApi majorApi;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private Long college01Id;

    /** 01 学院首个专业(工号自动生成归属,MajorDto.id 为字符串契约) */
    private String csMajorId;

    /** 教师A生成工号(登录、ownerId 断言与管理员代查用) */
    private String teacherANo;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdScheduleIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession studentASession;
    private MockHttpSession teacherASession;
    private long courseAId;
    private long courseBId;
    private long studentAId;
    private long studentBId;
    private long teacherAId;

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftover();
        createdCourseIds.clear();
        createdEnrollmentIds.clear();
        createdStudentIds.clear();
        createdScheduleIds.clear();
        createdUsernames.clear();
        createdTeacherNos.clear();
        createSemesterMaster(SEMESTER);
        createSemesterMaster(SEMESTER_NO_CONFIG);
        createAccount("admin_c12", "Passw0rd", Role.ADMIN, null);
        adminSession = login("admin_c12", "Passw0rd");

        // C-09 学期配置(默认 10 节)
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        // B-12 归属增强:教师造数须携带 collegeId(01 计算机学院)
        college01Id = Long.parseLong(collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo()))
                .findFirst()
                .orElseThrow()
                .id());
        csMajorId = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow().id();
        teacherAId = createTeacher(TEACHER_A, "课表王老师");
        long teacherBId = createTeacher(TEACHER_B, "课表李老师");
        teacherANo = teacherRepository.findById(teacherAId).orElseThrow().getTeacherNo();
        courseAId = createCourse("CS311", "课表课程A", teacherAId);
        courseBId = createCourse("CS312", "课表课程B", teacherBId);
        studentAId = createStudent(STU_A_NO, "课表小明");
        studentBId = createStudent(STU_B_NO, "课表小红");

        studentASession = login(STU_A_NO, "Passw0rd");
        // 教师自动账号初始密码 = 工号后 6 位(AccountApiImpl.initialPassword)
        teacherASession = login(teacherANo, teacherANo.substring(Math.max(0, teacherANo.length() - 6)));
    }

    @AfterEach
    void cleanup() {
        createdEnrollmentIds.forEach(enrollmentRepository::deleteById);
        cleanLeftover();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c12").ifPresent(accountRepository::delete);
    }

    private void cleanLeftover() {
        scheduleRepository.deleteAll();
        semesterConfigRepository.deleteAll();
        List<String> semesters = List.of(SEMESTER, SEMESTER_NO_CONFIG);
        List<String> fixedNos = List.of("CS311", "CS312");
        courseRepository.findAll().stream()
                .filter(c -> fixedNos.contains(c.getCourseNo()) || semesters.contains(c.getSemester()))
                .forEach(courseRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER).ifPresent(semesterRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER_NO_CONFIG).ifPresent(semesterRepository::delete);
        studentRepository.findAll().stream()
                .filter(s -> STU_A_NO.equals(s.getStudentNo()) || STU_B_NO.equals(s.getStudentNo()))
                .forEach(studentRepository::delete);
        teacherRepository.findAll().stream()
                .filter(t -> createdTeacherNos.contains(t.getTeacherNo()))
                .forEach(teacherRepository::delete);
        accountRepository.findByUsername(STU_A_NO).ifPresent(accountRepository::delete);
        accountRepository.findByUsername(STU_B_NO).ifPresent(accountRepository::delete);
        createdTeacherNos.forEach(no ->
                accountRepository.findByUsername(no).ifPresent(accountRepository::delete));
    }

    /** 学生本人课表:有效选课→排课,节次时间映射随课表返回;管理员按学号代查一致 */
    @Test
    void studentTimetable_enrolledCourses_andAdminLookup() throws Exception {
        enroll(studentAId, courseAId);
        enroll(studentAId, courseBId);
        createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");
        createSchedule(courseBId, 2, 3, 4, "1-16", "GJ01-108");

        // 学生本人(会话 refId)
        mockMvc.perform(get("/api/schedules/student").session(studentASession)
                        .param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.ownerId").value(STU_A_NO))
                .andExpect(jsonPath("$.data.ownerName").value("课表小明"))
                .andExpect(jsonPath("$.data.sections.length()").value(10))
                .andExpect(jsonPath("$.data.sections[0].startTime").value("08:00"))
                .andExpect(jsonPath("$.data.entries.length()").value(2));

        // 管理员按学号代查
        mockMvc.perform(get("/api/schedules/student").session(adminSession)
                        .param("studentNo", STU_A_NO).param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.entries.length()").value(2));
    }

    /** 退课即时消失(验收口径):CS312 置已退后学生课表仅剩 CS311 */
    @Test
    void dropCourse_disappearsImmediately() throws Exception {
        Long enrollmentA = enroll(studentAId, courseAId);
        Long enrollmentB = enroll(studentAId, courseBId);
        createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");
        createSchedule(courseBId, 2, 3, 4, "1-16", "GJ01-108");

        enrollmentRepository.findById(enrollmentB).ifPresent(e -> {
            e.setStatus("已退");
            e.setDropTime(LocalDateTime.now());
            enrollmentRepository.save(e);
        });

        mockMvc.perform(get("/api/schedules/student").session(studentASession)
                        .param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.entries.length()").value(1))
                .andExpect(jsonPath("$.data.entries[0].courseNo").value("CS311"));

        enrollmentRepository.deleteById(enrollmentA);
        createdEnrollmentIds.remove(enrollmentA);
    }

    /** 教师课表:任教教学班排课;班级课表:学生选课并集去重(两生选课交叠仍两门) */
    @Test
    void teacher_and_class_timetables() throws Exception {
        enroll(studentAId, courseAId);
        enroll(studentBId, courseAId);
        enroll(studentBId, courseBId);
        createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");
        createSchedule(courseBId, 2, 3, 4, "1-16", "GJ01-108");

        // 教师本人(王老师任教 CS311)
        mockMvc.perform(get("/api/schedules/teacher").session(teacherASession)
                        .param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerId").value(teacherANo))
                .andExpect(jsonPath("$.data.ownerName").value("课表王老师"))
                .andExpect(jsonPath("$.data.entries.length()").value(1))
                .andExpect(jsonPath("$.data.entries[0].courseNo").value("CS311"));

        // 班级课表:两生选课并集去重 = CS311+CS312
        mockMvc.perform(get("/api/schedules/class").session(studentASession)
                        .param("className", CLASS_NAME).param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerId").value(CLASS_NAME))
                .andExpect(jsonPath("$.data.entries.length()").value(2));

        // 管理员代查教师课表
        mockMvc.perform(get("/api/schedules/teacher").session(adminSession)
                        .param("teacherNo", teacherANo).param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.entries.length()").value(1));
    }

    /** 学期上下文 4012(无配置学期);越权 403(教师查学生视角/学生查教师视角) */
    @Test
    void semester4012_andRoleForbidden() throws Exception {
        enroll(studentAId, courseAId);
        createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");

        // 无配置学期主数据存在但无 semester_config → 4012(课表需节次映射)
        mockMvc.perform(get("/api/schedules/student").session(studentASession)
                        .param("semester", SEMESTER_NO_CONFIG))
                .andExpect(jsonPath("$.code").value(4012));

        // 教师查学生视角 403(方法级角色限制)
        mockMvc.perform(get("/api/schedules/student").session(teacherASession)
                        .param("semester", SEMESTER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 学生查教师视角 403
        mockMvc.perform(get("/api/schedules/teacher").session(studentASession)
                        .param("semester", SEMESTER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    /** SchedulePort:occupy 复用三层校验(同槽 4008)/reschedule 变更/release 释放后课表消失 */
    @Test
    void schedulePort_occupy_conflict_reschedule_release() throws Exception {
        enroll(studentAId, courseAId);
        enroll(studentBId, courseBId);
        String scheduleA = createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");

        // occupy 与 CS311 同场地同时段周次相交 → 4008(复用 C-11 校验,申请流程回滚)
        assertThatThrownBy(() -> schedulePort.occupy(courseBId,
                        new ScheduleSlotDto(1, 1, 2, "8-16", "GJ01-302")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.VENUE_TIME_CONFLICT);

        // occupy 合法占用(不同时段)
        String occupied = schedulePort.occupy(courseBId,
                new ScheduleSlotDto(3, 5, 6, "1-16", "GJ01-302"));
        assertThat(occupied).isNotBlank();
        Long occupiedId = Long.parseLong(occupied);
        createdScheduleIds.add(occupiedId);

        // reschedule 变更 occupied 到新时段(排除自身)
        schedulePort.reschedule(occupiedId, new ScheduleSlotDto(4, 7, 8, "1-16", "GJ01-108"));
        mockMvc.perform(get("/api/schedules/" + occupiedId).session(adminSession))
                .andExpect(jsonPath("$.data.dayOfWeek").value(4))
                .andExpect(jsonPath("$.data.venueId").value("GJ01-108"));

        // release 释放后学生课表即时消失
        schedulePort.release(occupiedId);
        mockMvc.perform(get("/api/schedules/class").session(adminSession)
                        .param("className", CLASS_NAME).param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.entries.length()").value(1));
    }

    private void createSemesterMaster(String semesterCode) {
        Semester semester = new Semester();
        semester.setSemesterCode(semesterCode);
        semester.setName(semesterCode + " 课表测试学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    private Long enroll(long studentId, long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setStudentId(studentId);
        enrollment.setCourseId(courseId);
        enrollment.setStatus("已选");
        enrollment.setEnrollTime(LocalDateTime.now());
        Long id = enrollmentRepository.save(enrollment).getId();
        createdEnrollmentIds.add(id);
        return id;
    }

    private String createSchedule(long courseId, int day, int start, int end,
                                  String weeks, String venueId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/schedules").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":" + courseId + ",\"dayOfWeek\":" + day
                                + ",\"sectionStart\":" + start + ",\"sectionEnd\":" + end
                                + ",\"weeks\":\"" + weeks + "\",\"venueId\":\"" + venueId + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id");
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
        // B-12 归属增强契约:collegeId 必填;不传工号由后端自动生成(T+学院号+专业号+入职年份+流水)
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name
                                + "\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":" + csMajorId + ",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        // 教师账号由教师创建流程自动建立(username=工号,初始密码=工号后 6 位),测试无需手动创建
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdTeacherNos.add(teacherRepository.findById(id).orElseThrow().getTeacherNo());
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
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        return id;
    }

    private long createStudent(String studentNo, String name) {
        Student student = new Student();
        student.setStudentNo(studentNo);
        student.setName(name);
        student.setGender("男");
        student.setClassName(CLASS_NAME);
        student.setMajor("网络工程");
        student.setGradeYear(2099);
        student.setStatus("在读");
        student.setEnrollDate(LocalDate.of(2099, 9, 1));
        Long id = studentRepository.save(student).getId();
        createdStudentIds.add(id);
        createAccount(studentNo, "Passw0rd", Role.STUDENT, id);
        return id;
    }

    private void createAccount(String username, String password, Role role, Long refId) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setRefId(refId);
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
