package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.repository.StudentRepository;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-09 成绩统计自测:
 * 课程统计(平均/最高/最低/及格率含缺考计不及格、缓考不入分母、分数段五段、已退名单外成绩不参与)、
 * 班级统计(按学生汇总取均值、学期过滤、教师仅限本人课程)、CSV 导出(仅管理员+审计+UTF-8 BOM)、角色矩阵。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeStatisticsTest {

    private static final long TEST_ID_BASE = 910000L;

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
    private GradeRepository gradeRepository;

    @Autowired
    private CourseRepository courseRepository;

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

    @MockBean
    private EnrollmentApi enrollmentApi;

    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> studentIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private long teacherId;
    private long courseId1;
    private long courseId2;
    /** 自动生成的学号(CSV 导出断言使用) */
    private String s1No;
    private String s2No;
    private String s3No;
    private String s5No;
    private String s4No;
    private String s6No;

    @BeforeEach
    void setUp() throws Exception {
        // 本类统计/导出按名单口径全量扫描成绩表,先清扫可能遗留的孤儿 grade 行(成绩必须挂在选课上)
        jdbcTemplate.update(
                "DELETE g FROM grade g LEFT JOIN enrollment e ON g.enrollment_id = e.id WHERE e.id IS NULL");
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e09", "12345678a", Role.ADMIN);
        adminSession = login("admin_e09", "12345678a");

        teacherId = createTeacher("统计周老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, "12345678a");
        courseId1 = createCourse("GS9101", teacherId, "2026-2027-1");
        courseId2 = createCourse("GS9102", teacherId, "2027-2028-1");

        // 造数:course1 名单 5 人 — 92/55/73 有分数(后两者 published),1 缺考,1 缓考
        long s1 = createStudent("统计甲");
        long s2 = createStudent("统计乙");
        long s3 = createStudent("统计丙");
        long s4 = createStudent("统计丁");
        long s5 = createStudent("统计戊");
        // 名单外学生(选课已失效/未选):其成绩不得进入任何统计与导出
        long s6 = createStudent("统计庚");
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号供导出断言
        s1No = studentRepository.findById(s1).orElseThrow().getStudentNo();
        s2No = studentRepository.findById(s2).orElseThrow().getStudentNo();
        s3No = studentRepository.findById(s3).orElseThrow().getStudentNo();
        s5No = studentRepository.findById(s5).orElseThrow().getStudentNo();
        s4No = studentRepository.findById(s4).orElseThrow().getStudentNo();
        s6No = studentRepository.findById(s6).orElseThrow().getStudentNo();
        insertGrade(910061L, s1, courseId1, new BigDecimal("92"), new BigDecimal("4.00"), "已录入", true);
        insertGrade(910062L, s2, courseId1, new BigDecimal("55"), new BigDecimal("0.00"), "已录入", true);
        insertGrade(910063L, s3, courseId1, new BigDecimal("73"), new BigDecimal("2.30"), "已录入", false);
        insertGrade(910064L, s4, courseId1, null, null, "缺考", false);
        insertGrade(910065L, s5, courseId1, null, null, "缓考", false);
        // course2:s1 一门 80 已发布(班级统计按学期过滤应排除)
        insertGrade(910066L, s1, courseId2, new BigDecimal("80"), new BigDecimal("3.00"), "已录入", true);
        // 名单外学生的成绩(统计必须排除)
        insertGrade(910067L, s6, courseId1, new BigDecimal("10"), new BigDecimal("0.00"), "已录入", false);

        when(enrollmentApi.listActiveStudents(eq(courseId1))).thenReturn(List.of(
                new EnrollmentStudentDto(910061L, s1, s1No, "统计甲", "网工2401"),
                new EnrollmentStudentDto(910062L, s2, s2No, "统计乙", "网工2401"),
                new EnrollmentStudentDto(910063L, s3, s3No, "统计丙", "网工2401"),
                new EnrollmentStudentDto(910064L, s4, s4No, "统计丁", "网工2401"),
                new EnrollmentStudentDto(910065L, s5, s5No, "统计戊", "网工2401")));
        when(enrollmentApi.listActiveStudents(eq(courseId2))).thenReturn(List.of(
                new EnrollmentStudentDto(910066L, s1, s1No, "统计甲", "网工2401")));
        // 选课有效性:名单内的(学生,课程)对为 true;名单外(s6,course1)不桩 → 默认 false
        when(enrollmentApi.isActive(eq(s1), eq(courseId1))).thenReturn(true);
        when(enrollmentApi.isActive(eq(s2), eq(courseId1))).thenReturn(true);
        when(enrollmentApi.isActive(eq(s3), eq(courseId1))).thenReturn(true);
        when(enrollmentApi.isActive(eq(s4), eq(courseId1))).thenReturn(true);
        when(enrollmentApi.isActive(eq(s5), eq(courseId1))).thenReturn(true);
        when(enrollmentApi.isActive(eq(s1), eq(courseId2))).thenReturn(true);
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        jdbcTemplate.update("DELETE FROM audit_log WHERE action = 'GRADE_EXPORT'");
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e09").ifPresent(accountRepository::delete);
    }

    @Test
    void courseStatistics_mathAndRosterScope() throws Exception {
        // 有分数记录:92/55/73(已退学生的 10 分被排除) → count=3,avg=73.33,max=92,min=55
        // 及格率 = 2/(3+1缺考) = 0.5000(缓考不入分母);分数段 <60:1、70-79:1、90-100:1
        mockMvc.perform(get("/api/grades/statistics/course/" + courseId1).session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.count").value(3))
                .andExpect(jsonPath("$.data.avgScore").value(73.33))
                .andExpect(jsonPath("$.data.maxScore").value(92))
                .andExpect(jsonPath("$.data.minScore").value(55))
                .andExpect(jsonPath("$.data.passRate").value(0.5))
                .andExpect(jsonPath("$.data.distribution.length()").value(5))
                .andExpect(jsonPath("$.data.distribution[0].range").value("<60"))
                .andExpect(jsonPath("$.data.distribution[0].count").value(1))
                .andExpect(jsonPath("$.data.distribution[0].ratio").value(0.3333))
                .andExpect(jsonPath("$.data.distribution[2].range").value("70-79"))
                .andExpect(jsonPath("$.data.distribution[2].count").value(1))
                .andExpect(jsonPath("$.data.distribution[4].range").value("90-100"))
                .andExpect(jsonPath("$.data.distribution[4].count").value(1));

        // 管理员同样可查
        mockMvc.perform(get("/api/grades/statistics/course/" + courseId1).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.count").value(3));
    }

    @Test
    void courseStatistics_teacherOwnershipGuard() throws Exception {
        long otherTeacherId = createTeacher("统计吴老师");
        String otherNo = teacherRepository.findById(otherTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession otherTeacher = login(otherNo, "12345678a");

        mockMvc.perform(get("/api/grades/statistics/course/" + courseId1).session(otherTeacher))
                .andExpect(status().isForbidden());

        long s7 = createStudent("统计己");
        String s7No = studentRepository.findById(s7).orElseThrow().getStudentNo();
        MockHttpSession student = login(s7No, "12345678a");
        mockMvc.perform(get("/api/grades/statistics/course/" + courseId1).session(student))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/grades/statistics/course/" + courseId1).with(csrf().asHeader()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void classStatistics_perStudentAverages_semesterAndOwnership() throws Exception {
        // 班级+学期 2026-2027-1:每生平均分 甲=92、乙=55、丙=73 → 均值 73.33;
        // 绩点仅计已发布已录入:甲 4.00(92→封顶)、乙 0.00 → 均值 2.00;丙未发布不计入;
        // 及格率记录级:2/(3+1)=0.5;学生数 5
        mockMvc.perform(get("/api/grades/statistics/class")
                        .param("className", "网工2401")
                        .param("semester", "2026-2027-1")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.studentCount").value(5))
                .andExpect(jsonPath("$.data.avgScore").value(73.33))
                .andExpect(jsonPath("$.data.avgGpa").value(2.00))
                .andExpect(jsonPath("$.data.passRate").value(0.5));

        // 学期过滤:2027-2028-1 仅 course2(甲 80 已发布) → 平均分 80,绩点 3.00,及格率 1
        mockMvc.perform(get("/api/grades/statistics/class")
                        .param("className", "网工2401")
                        .param("semester", "2027-2028-1")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.studentCount").value(1))
                .andExpect(jsonPath("$.data.avgScore").value(80))
                .andExpect(jsonPath("$.data.avgGpa").value(3.00))
                .andExpect(jsonPath("$.data.passRate").value(1.0));

        // 其他教师:仅限本人课程(无课程在该班级学期内) → 学生数 0
        long otherTeacherId = createTeacher("统计郑老师");
        String otherNo = teacherRepository.findById(otherTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession otherTeacher = login(otherNo, "12345678a");
        mockMvc.perform(get("/api/grades/statistics/class")
                        .param("className", "网工2401")
                        .param("semester", "2026-2027-1")
                        .session(otherTeacher))
                .andExpect(jsonPath("$.data.studentCount").value(0))
                .andExpect(jsonPath("$.data.avgScore").doesNotExist());
    }

    @Test
    void teacherClasses_adminOnly_classSemesterPairs() throws Exception {
        // E-16 走查拍板:管理员按教师取其所带班级×学期(来自在修学生学籍班级去重)
        // 主教师名下 course1(2026-2027-1) 名单 5 人 + course2(2027-2028-1) 名单 1 人,班级均网工2401
        mockMvc.perform(get("/api/grades/statistics/teacher-classes")
                        .param("teacherId", String.valueOf(teacherId))
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].className").value("网工2401"))
                .andExpect(jsonPath("$.data[0].semester").value("2026-2027-1"))
                .andExpect(jsonPath("$.data[1].className").value("网工2401"))
                .andExpect(jsonPath("$.data[1].semester").value("2027-2028-1"));

        // 学期过滤:仅 course2
        mockMvc.perform(get("/api/grades/statistics/teacher-classes")
                        .param("teacherId", String.valueOf(teacherId))
                        .param("semester", "2027-2028-1")
                        .session(adminSession))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].semester").value("2027-2028-1"));

        // 教师不可用本接口(管理员差异化入口),403
        mockMvc.perform(get("/api/grades/statistics/teacher-classes")
                        .param("teacherId", String.valueOf(teacherId))
                        .session(teacherSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void export_xlsx_adminOnly_withAudit() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/grades/course/" + courseId1 + "/export")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new java.io.ByteArrayInputStream(bytes))) {
            org.apache.poi.ss.usermodel.Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("学号");
            assertThat(sheet.getRow(0).getCell(5).getStringCellValue()).isEqualTo("状态");
            // 名单按学号排序:s1 已录入 92/4.0,s4 缺考无成绩绩点;行序无关断言
            boolean enteredRowFound = false;
            boolean absentRowFound = false;
            java.util.Set<String> nos = new java.util.HashSet<>();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                org.apache.poi.ss.usermodel.Row row = sheet.getRow(i);
                String no = row.getCell(0).getStringCellValue();
                nos.add(no);
                if (no.equals(s1No)) {
                    enteredRowFound = true;
                    assertThat(row.getCell(1).getStringCellValue()).isEqualTo("统计甲");
                    assertThat(row.getCell(3).getStringCellValue()).isEqualTo("92.00");
                    assertThat(row.getCell(4).getStringCellValue()).isEqualTo("4.00");
                    assertThat(row.getCell(5).getStringCellValue()).isEqualTo("已录入");
                }
                if (no.equals(s4No)) {
                    absentRowFound = true;
                    assertThat(row.getCell(3).getStringCellValue()).isEmpty();
                    assertThat(row.getCell(5).getStringCellValue()).isEqualTo("缺考");
                }
            }
            assertThat(enteredRowFound).isTrue();
            assertThat(absentRowFound).isTrue();
            // 名单外学生的成绩不导出
            assertThat(nos).doesNotContain(s6No);
        }

        Long auditRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'GRADE_EXPORT'", Long.class);
        assertThat(auditRows).isGreaterThanOrEqualTo(1);

        // 教师导出:403(仅管理员)
        mockMvc.perform(get("/api/grades/course/" + courseId1 + "/export").session(teacherSession))
                .andExpect(status().isForbidden());

        // 未登录:401
        mockMvc.perform(get("/api/grades/course/" + courseId1 + "/export").with(csrf().asHeader()))
                .andExpect(status().isUnauthorized());
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId,
                              BigDecimal score, BigDecimal gradePoint, String status, boolean published) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
        grade.setScore(score);
        grade.setGradePoint(gradePoint);
        grade.setStatus(status);
        if (published) {
            grade.setPublishedAt(LocalDateTime.now());
        }
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(enrollmentId);
        return gradeRepository.findById(grade.getId()).orElseThrow();
    }

    private void createAccount(String username, String password, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        usernames.add(username);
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
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        String generatedNo = teacherRepository.findById(id).orElseThrow().getTeacherNo();
        teacherNos.add(generatedNo);
        usernames.add(generatedNo);
        return id;
    }

    private long createCourse(String courseNo, long teacherId, String semester) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩统计课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"" + semester + "\""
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

    private long createStudent(String name) throws Exception {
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
        studentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        usernames.add(generatedNo);
        return id;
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
