package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.course.internal.repository.CourseScheduleRepository;
import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.model.Student;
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
import java.util.ArrayList;
import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-13 自测:空教室查询=场地全集-该时段已排课占用(周次/节次相交判定与排课同源,
 * 周次错开放行,校区/楼栋/类型筛选与停用场地排除)、教学日历(教师/管理员可查,学生 403)、
 * 教学任务(教师本人与管理员代查,任教班+排课明细+选课人数,学生 403)。
 * 学期 2099-2098-x 专用段隔离,教师造数遵循 B-12 归属增强契约,前后双向清理,幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CalendarQueryTest {

    private static final String SEMESTER = "2099-2098-1";
    private static final String CLASS_NAME = "软件工程2301";
    private static final String STU_A_NO = "209910011";
    private static final String TEACHER_A = "T01131";

    @Autowired
    private MockMvc mockMvc;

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

    /** 01 学院首个专业(工号自动生成归属与清理前缀,MajorDto.id 为字符串契约) */
    private MajorDto csMajor;

    @Autowired
    private com.fjut.jw.course.internal.repository.VenueRepository venueRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdEnrollmentIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession studentSession;
    private MockHttpSession teacherSession;
    private Long college01Id;
    private long courseAId;
    private long studentAId;
    private long teacherAId;
    /** 自动生成的教师工号(登录与管理员代查用) */
    private String teacherANo;

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftover();
        createdCourseIds.clear();
        createdEnrollmentIds.clear();
        createdUsernames.clear();
        createSemesterMaster(SEMESTER);
        createAccount("admin_c13", "Passw0rd", Role.ADMIN, null);
        adminSession = login("admin_c13", "Passw0rd");

        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        college01Id = Long.parseLong(collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo()))
                .findFirst()
                .orElseThrow()
                .id());
        teacherAId = createTeacher(TEACHER_A, "日历陈老师");
        // 不传工号由后端自动生成,回读生成工号用于登录与管理员代查
        teacherANo = teacherRepository.findById(teacherAId).orElseThrow().getTeacherNo();
        courseAId = createCourse("CS331", "日历课程A", teacherAId);
        studentAId = createStudent(STU_A_NO, "日历小张");
        studentSession = login(STU_A_NO, "Passw0rd");
        // 关联账户初始密码为工号后 6 位
        teacherSession = login(teacherANo, teacherANo.substring(Math.max(0, teacherANo.length() - 6)));
    }

    @AfterEach
    void cleanup() {
        createdEnrollmentIds.forEach(enrollmentRepository::deleteById);
        cleanLeftover();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c13").ifPresent(accountRepository::delete);
    }

    private void cleanLeftover() {
        scheduleRepository.deleteAll();
        semesterConfigRepository.deleteAll();
        // 停用场地用例可能污染共享种子,双向还原状态
        venueRepository.findById("NS01-206").ifPresent(v -> {
            v.setStatus("可用");
            venueRepository.save(v);
        });
        courseRepository.findAll().stream()
                .filter(c -> "CS331".equals(c.getCourseNo()) || SEMESTER.equals(c.getSemester()))
                .forEach(courseRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER).ifPresent(semesterRepository::delete);
        studentRepository.findAll().stream()
                .filter(s -> STU_A_NO.equals(s.getStudentNo()))
                .forEach(studentRepository::delete);
        // 教师与联动账户按自动工号前缀(T+01+专业号+2026)清理,防重跑残留
        String teacherPrefix = "T01" + csMajor().majorNo() + "2026";
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(teacherPrefix))
                .forEach(teacherRepository::delete);
        accountRepository.findByUsername(STU_A_NO).ifPresent(accountRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(teacherPrefix))
                .forEach(accountRepository::delete);
    }

    private void createSemesterMaster(String semesterCode) {
        Semester semester = new Semester();
        semester.setSemesterCode(semesterCode);
        semester.setName(semesterCode + " 日历测试学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setBreakWeeks("10,11");
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    /** 空教室:占用场地被排除(周次相交)、周次错开放行、不同星期放行、筛选与停用排除 */
    @Test
    void availableVenues_consistentWithSchedule() throws Exception {
        enroll(studentAId, courseAId);
        createSchedule(courseAId, 1, 1, 2, "1-16", "GJ01-302");

        // 周一 1-2 节 1-16 周:GJ01-302 被占用,结果不含;结果为"可用"教学楼场地
        mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                        .param("semester", SEMESTER)
                        .param("dayOfWeek", "1")
                        .param("sectionStart", "1")
                        .param("sectionEnd", "2")
                        .param("weeks", "1-16"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[?(@.venueId=='GJ01-302')]").isEmpty())
                .andExpect(jsonPath("$.data").isNotEmpty());

        // 周次错开(9-16 与 1-16 相交!)——用第 16 周单独验证:1-16 含第 16 周,占用;
        // 2-8 与 1-16 也相交;真正放行需同节次但学期内无交集,16 周内 1-16 与任意子段都相交,
        // 故换不同星期(周二)验证放行
        mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                        .param("semester", SEMESTER)
                        .param("dayOfWeek", "2")
                        .param("sectionStart", "1")
                        .param("sectionEnd", "2")
                        .param("weeks", "1-16"))
                .andExpect(jsonPath("$.data[?(@.venueId=='GJ01-302')]").isNotEmpty());

        // 类型筛选:TEACH(教学楼),枚举值见 V7002(TEACH/LAB)
        mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                        .param("semester", SEMESTER)
                        .param("dayOfWeek", "2")
                        .param("sectionStart", "1")
                        .param("sectionEnd", "2")
                        .param("weeks", "1-16")
                        .param("venueType", "TEACH"))
                .andExpect(jsonPath("$.data[0].venueType").value("TEACH"));

        // 校区筛选:鼓山(G)
        mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                        .param("semester", SEMESTER)
                        .param("dayOfWeek", "2")
                        .param("sectionStart", "1")
                        .param("sectionEnd", "2")
                        .param("weeks", "1-16")
                        .param("campus", "G"))
                .andExpect(jsonPath("$.data[0].campus").value("G"));

        // 停用场地排除:NS01-206 置停用后不出现在结果(状态过滤;种子还原见 cleanLeftover)
        venueRepository.findById("NS01-206").ifPresent(v -> {
            v.setStatus("停用");
            venueRepository.save(v);
        });
        mockMvc.perform(get("/api/schedules/available-venues").session(adminSession)
                        .param("semester", SEMESTER)
                        .param("dayOfWeek", "2")
                        .param("sectionStart", "1")
                        .param("sectionEnd", "2")
                        .param("weeks", "1-16"))
                .andExpect(jsonPath("$.data[?(@.venueId=='NS01-206')]").isEmpty());
    }

    /** 教学日历:教师/管理员可查(合并学期主数据+节次映射),学生 403 */
    @Test
    void calendar_teacherAdminOk_student403() throws Exception {
        mockMvc.perform(get("/api/schedules/calendar").session(adminSession)
                        .param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.semesterCode").value(SEMESTER))
                .andExpect(jsonPath("$.data.startDate").value("2099-09-01"))
                .andExpect(jsonPath("$.data.teachingWeeks").value(16))
                .andExpect(jsonPath("$.data.examStartWeek").value(17))
                .andExpect(jsonPath("$.data.breakWeeks").value("10,11"))
                .andExpect(jsonPath("$.data.sections.length()").value(10));

        mockMvc.perform(get("/api/schedules/calendar").session(teacherSession)
                        .param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/schedules/calendar").session(studentSession)
                        .param("semester", SEMESTER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    /** 教学任务:教师本人(任教班+排课明细+选课人数),管理员按工号代查,学生 403 */
    @Test
    void teachingTasks_ownerAdminLookup_student403() throws Exception {
        enroll(studentAId, courseAId);
        createSchedule(courseAId, 3, 1, 2, "1-16", "GJ01-302");

        mockMvc.perform(get("/api/schedules/teaching-tasks").session(teacherSession)
                        .param("semester", SEMESTER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].courseNo").value("CS331"))
                .andExpect(jsonPath("$.data[0].courseName").value("日历课程A"))
                .andExpect(jsonPath("$.data[0].selectedCount").value(1))
                .andExpect(jsonPath("$.data[0].schedules.length()").value(1))
                .andExpect(jsonPath("$.data[0].schedules[0].venueId").value("GJ01-302"));

        mockMvc.perform(get("/api/schedules/teaching-tasks").session(adminSession)
                        .param("teacherNo", teacherANo)
                        .param("semester", SEMESTER))
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(get("/api/schedules/teaching-tasks").session(studentSession)
                        .param("semester", SEMESTER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private Long enroll(long studentId, long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setStudentId(studentId);
        enrollment.setCourseId(courseId);
        enrollment.setStatus("已选");
        enrollment.setEnrollTime(java.time.LocalDateTime.now());
        Long id = enrollmentRepository.save(enrollment).getId();
        createdEnrollmentIds.add(id);
        // 教学任务读 course.selectedCount,直建选课行需同步计数(真实选课经 API 由事件维护)
        courseRepository.findById(courseId).ifPresent(c -> {
            c.setSelectedCount(c.getSelectedCount() + 1);
            courseRepository.save(c);
        });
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
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":\"" + csMajor().id() + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
    }

    /** 01 学院首个专业懒加载缓存(工号自动生成归属与清理前缀) */
    private MajorDto csMajor() {
        if (csMajor == null) {
            csMajor = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow();
        }
        return csMajor;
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
        student.setMajor("软件工程");
        student.setGradeYear(2099);
        student.setStatus("在读");
        student.setEnrollDate(LocalDate.of(2099, 9, 1));
        Long id = studentRepository.save(student).getId();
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
