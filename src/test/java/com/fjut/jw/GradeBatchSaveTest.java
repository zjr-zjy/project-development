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
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-04 批量保存自测(预开发,联调依赖 D-05 名单实现):
 * 成绩+缺考混合保存成功并换算绩点、范围校验整批回滚、乐观锁 6004、已发布 6005、
 * 记录归属 6002、选课失效 6006、超过 100 条 6007、教师课程归属 403、角色与登录守卫。
 * 测试数据使用 910000+ 的测试专用主键段;EnrollmentApi 以 Mock 模拟 D-05 契约。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeBatchSaveTest {

    private static final long TEST_ID_BASE = 910000L;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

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
    private long courseId;

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e04", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e04", "Passw0rd");

        teacherId = createTeacher("成绩王老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        courseId = createCourse("GE9001", teacherId);
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e04").ifPresent(accountRepository::delete);
    }

    @Test
    void batchSave_success_updatesScoreAbsentAndPoint() throws Exception {
        Grade g1 = insertGrade(910011L, 910001L, courseId);
        Grade g2 = insertGrade(910012L, 910002L, courseId);
        mockRoster(courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        String body = """
                {"items":[
                  {"gradeId":"%d","score":88.5,"updatedAt":"%s"},
                  {"gradeId":"%d","status":"缺考","updatedAt":"%s"}
                ]}""".formatted(g1.getId(), fmt(g1.getUpdatedAt()), g2.getId(), fmt(g2.getUpdatedAt()));

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        Grade saved1 = gradeRepository.findById(g1.getId()).orElseThrow();
        assertThat(saved1.getScore()).isEqualByComparingTo("88.5");
        assertThat(saved1.getStatus()).isEqualTo("已录入");
        assertThat(saved1.getGradePoint()).isEqualByComparingTo("3.85");
        assertThat(saved1.getRecordedBy()).isEqualTo(teacherId);
        assertThat(saved1.getRecordedAt()).isNotNull();

        Grade saved2 = gradeRepository.findById(g2.getId()).orElseThrow();
        assertThat(saved2.getStatus()).isEqualTo("缺考");
        assertThat(saved2.getScore()).isNull();
        assertThat(saved2.getGradePoint()).isNull();
    }

    @Test
    void batchSave_outOfRange_rollsBackWholeBatch() throws Exception {
        Grade g1 = insertGrade(910013L, 910003L, courseId);
        Grade g2 = insertGrade(910014L, 910004L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        String body = """
                {"items":[
                  {"gradeId":"%d","score":90,"updatedAt":"%s"},
                  {"gradeId":"%d","score":150,"updatedAt":"%s"}
                ]}""".formatted(g1.getId(), fmt(g1.getUpdatedAt()), g2.getId(), fmt(g2.getUpdatedAt()));

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6001));

        // 整批回滚:合法条目也不落库
        Grade after = gradeRepository.findById(g1.getId()).orElseThrow();
        assertThat(after.getScore()).isNull();
        assertThat(after.getStatus()).isEqualTo("待录入");
    }

    @Test
    void batchSave_versionConflict_returns6004() throws Exception {
        Grade g = insertGrade(910015L, 910005L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"score\":77,\"updatedAt\":\"2000-01-01 00:00:00\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6004));
    }

    @Test
    void batchSave_publishedGrade_returns6005() throws Exception {
        Grade g = insertGrade(910016L, 910006L, courseId);
        Grade published = gradeRepository.findById(g.getId()).orElseThrow();
        published.setPublishedAt(LocalDateTime.now());
        gradeRepository.save(published);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"score\":80,\"updatedAt\":\"" + fmt(g.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6005));
    }

    @Test
    void batchSave_gradeNotInCourse_returns6002() throws Exception {
        Grade foreign = insertGrade(910017L, 910007L, 999999L);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + foreign.getId()
                                + "\",\"score\":80,\"updatedAt\":\"" + fmt(foreign.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6002));
    }

    @Test
    void batchSave_inactiveEnrollment_returns6006() throws Exception {
        Grade g = insertGrade(910018L, 910008L, courseId);
        when(enrollmentApi.isActive(eq(910008L), eq(courseId))).thenReturn(false);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"score\":80,\"updatedAt\":\"" + fmt(g.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6006));
    }

    @Test
    void batchSave_overLimit_returns6007() throws Exception {
        Grade g = insertGrade(910019L, 910009L, courseId);
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < 101; i++) {
            if (i > 0) {
                items.append(",");
            }
            items.append("{\"gradeId\":\"").append(g.getId()).append("\",\"score\":60,\"updatedAt\":\"")
                    .append(fmt(g.getUpdatedAt())).append("\"}");
        }

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[" + items + "]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(6007));
    }

    @Test
    void batchSave_missingScoreAndStatus_returns9000() throws Exception {
        Grade g = insertGrade(910020L, 910010L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"updatedAt\":\"" + fmt(g.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    @Test
    void rosterAndBatch_teacherOwnershipAndRoleGuards() throws Exception {
        mockRoster(courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        // 本人教师:名单 200
        mockMvc.perform(get("/api/grades/course/" + courseId).session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        // 其他教师:名单 403
        long otherTeacherId = createTeacher("成绩李老师");
        String otherNo = teacherRepository.findById(otherTeacherId).orElseThrow().getTeacherNo();
        MockHttpSession otherTeacher = login(otherNo, otherNo.substring(Math.max(0, otherNo.length() - 6)));
        mockMvc.perform(get("/api/grades/course/" + courseId).session(otherTeacher))
                .andExpect(status().isForbidden());

        // 管理员:名单 200
        mockMvc.perform(get("/api/grades/course/" + courseId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        // 管理员批量保存:403(录入仅教师)
        Grade g = insertGrade(910021L, 910011L, courseId);
        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"score\":80,\"updatedAt\":\"" + fmt(g.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());

        // 学生:名单 403
        MockHttpSession student = createAndLoginStudent("成绩学生甲");
        mockMvc.perform(get("/api/grades/course/" + courseId).session(student))
                .andExpect(status().isForbidden());

        // 未登录:401
        mockMvc.perform(get("/api/grades/course/" + courseId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(enrollmentId);
        // updated_at 由数据库默认值维护,回读获取真实版本号
        return gradeRepository.findById(grade.getId()).orElseThrow();
    }

    private void mockRoster(long courseId) {
        when(enrollmentApi.listActiveStudents(eq(courseId))).thenReturn(List.of(
                new EnrollmentStudentDto(910011L, 910001L, "3248938001", "成绩学生甲", "网工2401"),
                new EnrollmentStudentDto(910012L, 910002L, "3248938002", "成绩学生乙", "网工2401")));
    }

    private String fmt(LocalDateTime time) {
        return time.format(FORMATTER);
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

    private long createCourse(String courseNo, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩批量课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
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
        studentIds.add(id);
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号用于登录与清理
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        usernames.add(generatedNo);
        return login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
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
