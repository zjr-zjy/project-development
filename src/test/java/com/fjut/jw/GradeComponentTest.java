package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.internal.application.GradeService;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeRatio;
import com.fjut.jw.grade.internal.infrastructure.GradeRatioRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest.BatchGradeItem;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.CurrentUserDto;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * E-12 分项成绩录入自测:
 * 分项模式按课程比例加权取整、DEFAULT 默认模板回落、分项完整性 6011、范围 6011、
 * 总评/缺考缓考与分项互斥 9000、实验仅教师 6012(服务层防线)、管理员单列代录成功且实验留空、
 * 单列模式清空历史分项、管理员批量保存入口 403(一期口径回归)。
 * 测试数据使用 920000+ 的测试专用主键段;EnrollmentApi 以 Mock 模拟 D-05 契约。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeComponentTest {

    private static final long TEST_ID_BASE = 920000L;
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
    private GradeService gradeService;

    @Autowired
    private GradeRepository gradeRepository;

    @Autowired
    private GradeRatioRepository gradeRatioRepository;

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
    private final List<String> ratioCourseIds = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private CurrentUserDto teacherUser;
    private CurrentUserDto adminUser;
    private long teacherId;
    private long courseId;
    private String courseNo;

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        studentIds.clear();
        teacherNos.clear();
        usernames.clear();
        ratioCourseIds.clear();

        createAccount("admin_e12", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e12", "Passw0rd");
        adminUser = new CurrentUserDto(-1L, "admin_e12", "管理员", Role.ADMIN, null);

        teacherId = createTeacher("T01941", "分项王老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        teacherUser = new CurrentUserDto(-2L, generatedNo, "分项王老师", Role.TEACHER, teacherId);
        courseId = createCourse("GE9101", teacherId);
        courseNo = "GE9101";
    }

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        ratioCourseIds.forEach(gradeRatioRepository::deleteById);
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e12").ifPresent(accountRepository::delete);
    }

    @Test
    void componentMode_withCourseRatio_computesWeightedTotal() {
        Grade g = insertGrade(920011L, 920001L, courseId);
        saveCourseRatio(courseNo, "30", "10", "10", "50");
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), null, null,
                g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("70"), new BigDecimal("85")), teacherUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        // (90*30 + 80*10 + 70*10 + 85*50)/100 = 84.50 → 四舍五入取整 85
        assertThat(saved.getScore()).isEqualByComparingTo("85");
        assertThat(saved.getHomeworkScore()).isEqualByComparingTo("90");
        assertThat(saved.getRoutineScore()).isEqualByComparingTo("80");
        assertThat(saved.getExperimentScore()).isEqualByComparingTo("70");
        assertThat(saved.getFinalScore()).isEqualByComparingTo("85");
        assertThat(saved.getStatus()).isEqualTo("已录入");
        assertThat(saved.getGradePoint()).isEqualByComparingTo("3.50");
    }

    @Test
    void componentMode_fallsBackToDefaultTemplate() {
        Grade g = insertGrade(920012L, 920002L, courseId);
        // 不设课程比例,回落 DEFAULT 模板(20/10/20/50)
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), null, null,
                g.getUpdatedAt(), new BigDecimal("80"), new BigDecimal("90"),
                new BigDecimal("70"), new BigDecimal("60")), teacherUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        // (80*20 + 90*10 + 70*20 + 60*50)/100 = 69.00 → 69
        assertThat(saved.getScore()).isEqualByComparingTo("69");
        assertThat(saved.getGradePoint()).isEqualByComparingTo("1.90");
    }

    @Test
    void componentMode_missingComponent_returns6011() {
        Grade g = insertGrade(920013L, 920003L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        assertThatThrownBy(() -> batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()),
                null, null, g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                null, new BigDecimal("85")), teacherUser))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().getCode()).isEqualTo(6011));
        // 整批回滚:分项不落库
        Grade after = gradeRepository.findById(g.getId()).orElseThrow();
        assertThat(after.getScore()).isNull();
        assertThat(after.getHomeworkScore()).isNull();
    }

    @Test
    void componentMode_outOfRange_returns6011() {
        Grade g = insertGrade(920014L, 920004L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        assertThatThrownBy(() -> batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()),
                null, null, g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("101"), new BigDecimal("85")), teacherUser))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().getCode()).isEqualTo(6011));
    }

    @Test
    void componentMode_scoreAndComponentMutex_returns9000() {
        Grade g = insertGrade(920015L, 920005L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        assertThatThrownBy(() -> batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()),
                new BigDecimal("85"), null, g.getUpdatedAt(), new BigDecimal("90"),
                new BigDecimal("80"), new BigDecimal("70"), new BigDecimal("85")), teacherUser))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().getCode()).isEqualTo(9000));
    }

    @Test
    void componentMode_absentWithComponents_returns9000() {
        Grade g = insertGrade(920016L, 920006L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        assertThatThrownBy(() -> batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()),
                null, "缺考", g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("70"), new BigDecimal("85")), teacherUser))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().getCode()).isEqualTo(9000));
    }

    @Test
    void singleMode_clearsPreviousComponents() {
        Grade g = insertGrade(920017L, 920007L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);
        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), null, null,
                g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("70"), new BigDecimal("85")), teacherUser);

        // 教师改用单列总分模式覆盖:分项列清空
        LocalDateTime version = gradeRepository.findById(g.getId()).orElseThrow().getUpdatedAt();
        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), new BigDecimal("82"),
                null, version), teacherUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        assertThat(saved.getScore()).isEqualByComparingTo("82");
        assertThat(saved.getHomeworkScore()).isNull();
        assertThat(saved.getRoutineScore()).isNull();
        assertThat(saved.getExperimentScore()).isNull();
        assertThat(saved.getFinalScore()).isNull();
    }

    @Test
    void absentFlag_clearsComponents() {
        Grade g = insertGrade(920018L, 920008L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);
        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), null, null,
                g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("70"), new BigDecimal("85")), teacherUser);

        LocalDateTime version = gradeRepository.findById(g.getId()).orElseThrow().getUpdatedAt();
        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), null, "缺考", version),
                teacherUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo("缺考");
        assertThat(saved.getScore()).isNull();
        assertThat(saved.getGradePoint()).isNull();
        assertThat(saved.getHomeworkScore()).isNull();
        assertThat(saved.getExperimentScore()).isNull();
    }

    @Test
    void adminServiceBatch_experimentComponent_returns6012() {
        Grade g = insertGrade(920019L, 920009L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        // 服务层防线:管理员提供实验分项 → 6012(控制器入口另有 403 一期口径)
        assertThatThrownBy(() -> batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()),
                null, null, g.getUpdatedAt(), new BigDecimal("90"), new BigDecimal("80"),
                new BigDecimal("70"), new BigDecimal("85")), adminUser))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode().getCode()).isEqualTo(6012));
    }

    @Test
    void adminServiceBatch_singleScoreMode_okExperimentLeftEmpty() {
        Grade g = insertGrade(920020L, 920010L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        // 管理员代录走单列总分模式:实验列锁定留空
        batchSaveViaService(g, new BatchGradeItem(String.valueOf(g.getId()), new BigDecimal("76"),
                null, g.getUpdatedAt()), adminUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        assertThat(saved.getScore()).isEqualByComparingTo("76");
        assertThat(saved.getExperimentScore()).isNull();
        assertThat(saved.getRecordedBy()).isEqualTo(adminUser.refId());
    }

    @Test
    void adminMvcBatch_forbidden403() throws Exception {
        Grade g = insertGrade(920021L, 920011L, courseId);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);

        mockMvc.perform(put("/api/grades/course/" + courseId + "/batch")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"gradeId\":\"" + g.getId()
                                + "\",\"score\":80,\"updatedAt\":\"" + fmt(g.getUpdatedAt()) + "\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden());
    }

    private void batchSaveViaService(Grade grade, BatchGradeItem item, CurrentUserDto user) {
        gradeService.batchSave(courseId, new BatchGradeRequest(List.of(item)), user);
    }

    private void saveCourseRatio(String ratioCourseId, String homework, String routine,
                                 String experiment, String finale) {
        GradeRatio ratio = gradeRatioRepository.findById(ratioCourseId).orElseGet(GradeRatio::new);
        ratio.setCourseId(ratioCourseId);
        ratio.setHomeworkWeight(new BigDecimal(homework));
        ratio.setRoutineWeight(new BigDecimal(routine));
        ratio.setExperimentWeight(new BigDecimal(experiment));
        ratio.setFinalWeight(new BigDecimal(finale));
        ratio.setLocked(Boolean.FALSE);
        gradeRatioRepository.save(ratio);
        if (!GradeRatio.DEFAULT_TEMPLATE_ID.equals(ratioCourseId)) {
            ratioCourseIds.add(ratioCourseId);
        }
    }

    private Grade insertGrade(long enrollmentId, long studentId, long courseId) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
        gradeRepository.save(grade);
        gradeEnrollmentIds.add(enrollmentId);
        return gradeRepository.findById(grade.getId()).orElseThrow();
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

    private long createTeacher(String teacherNo, String name) throws Exception {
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
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"分项录入课程\",\"credits\":3.0"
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
