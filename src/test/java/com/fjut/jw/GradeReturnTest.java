package com.fjut.jw;

import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.grade.GradePort;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeChangeLog;
import com.fjut.jw.grade.internal.infrastructure.GradeChangeLogRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest.BatchGradeItem;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;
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
 * E-13 成绩返回自测:
 * 已发布成绩回退为录入态(published_at 清空、status/score 保留)、留痕 grade_change_log
 * (原因/操作人/前后成绩一致)、原因不足 5 字拒绝、无已发布成绩与重复回退幂等返回 0、
 * 回退后教师可继续批量保存修改(乐观锁链路不绕过)。
 * 测试数据使用 925000+ 的测试专用主键段;EnrollmentApi 以 Mock 模拟 D-05 契约。
 */
@SpringBootTest
@AutoConfigureMockMvc
class GradeReturnTest {

    private static final long TEST_ID_BASE = 925000L;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String RETURN_REASON = "学生成绩核算有误,提交返回申请重新录入";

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
    private GradePort gradePort;

    @Autowired
    private com.fjut.jw.grade.internal.application.GradeService gradeService;

    @Autowired
    private GradeRepository gradeRepository;

    @Autowired
    private GradeChangeLogRepository gradeChangeLogRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private com.fjut.jw.teacher.internal.repository.TeacherRepository teacherRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private com.fjut.jw.enrollment.EnrollmentApi enrollmentApi;

    private MockHttpSession adminSession;
    private MockHttpSession teacherSession;
    private CurrentUserDto teacherUser;
    private long teacherId;
    private long courseId;

    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> logGradeIds = new ArrayList<>();
    private final List<String> teacherNos = new ArrayList<>();
    private final List<String> usernames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        gradeEnrollmentIds.clear();
        courseIds.clear();
        logGradeIds.clear();
        teacherNos.clear();
        usernames.clear();

        createAccount("admin_e13", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_e13", "Passw0rd");

        teacherId = createTeacher("T01973", "返回王老师");
        String generatedNo = teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
        teacherSession = login(generatedNo, generatedNo.substring(Math.max(0, generatedNo.length() - 6)));
        teacherUser = new CurrentUserDto(-2L, generatedNo, "返回王老师", Role.TEACHER, teacherId);
        courseId = createCourse("GE9301", teacherId);
    }

    @AfterEach
    void cleanup() {
        if (!logGradeIds.isEmpty()) {
            jdbcTemplate.update("DELETE FROM grade_change_log WHERE grade_id IN (" +
                    logGradeIds.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("-1") + ")");
            logGradeIds.clear();
        }
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        courseIds.forEach(courseRepository::deleteById);
        teacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        teacherNos.forEach(no -> accountRepository.findAll().stream()
                .filter(a -> a.getUsername().equals(no))
                .forEach(accountRepository::delete));
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_e13").ifPresent(accountRepository::delete);
    }

    @Test
    void returnToTeacher_revertsPublishedGradesAndWritesLog() {
        Grade g1 = insertGrade(925011L, 925001L);
        Grade g2 = insertGrade(925012L, 925002L);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);
        batchSave(g1, "88");
        batchSave(g2, "缺考");
        publishViaJdbc(g1);
        publishViaJdbc(g2);

        int reverted = gradePort.returnToTeacher(courseId, RETURN_REASON, adminAccountId());

        assertThat(reverted).isEqualTo(2);
        Grade r1 = gradeRepository.findById(g1.getId()).orElseThrow();
        Grade r2 = gradeRepository.findById(g2.getId()).orElseThrow();
        // 发布标记清空,成绩值与状态保留
        assertThat(r1.getPublishedAt()).isNull();
        assertThat(r1.getScore()).isEqualByComparingTo("88");
        assertThat(r1.getStatus()).isEqualTo("已录入");
        assertThat(r2.getPublishedAt()).isNull();
        assertThat(r2.getStatus()).isEqualTo("缺考");
        assertThat(r2.getScore()).isNull();
        // 留痕:每条回退一条日志,前后成绩一致,原因与操作人来自审批上下文
        logGradeIds.add(g1.getId());
        logGradeIds.add(g2.getId());
        List<GradeChangeLog> logs = gradeChangeLogRepository.findAll().stream()
                .filter(l -> g1.getId().equals(l.getGradeId()) || g2.getId().equals(l.getGradeId()))
                .toList();
        assertThat(logs).hasSize(2);
        GradeChangeLog first = logs.stream()
                .filter(l -> g1.getId().equals(l.getGradeId())).findFirst().orElseThrow();
        assertThat(first.getOldScore()).isEqualByComparingTo("88");
        assertThat(first.getNewScore()).isEqualByComparingTo("88");
        assertThat(first.getReason()).isEqualTo(RETURN_REASON);
        assertThat(first.getOperatorId()).isEqualTo(adminAccountId());
    }

    @Test
    void returnToTeacher_courseWithoutPublished_returnsZero() {
        insertGrade(925013L, 925003L);
        int reverted = gradePort.returnToTeacher(courseId, RETURN_REASON, adminAccountId());
        assertThat(reverted).isZero();
        assertThat(gradeChangeLogRepository.findAll().stream()
                .noneMatch(l -> RETURN_REASON.equals(l.getReason()))).isTrue();
    }

    @Test
    void returnToTeacher_repeatCallIsIdempotent() {
        Grade g = insertGrade(925014L, 925004L);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);
        batchSave(g, "76");
        publishViaJdbc(g);

        int first = gradePort.returnToTeacher(courseId, RETURN_REASON, adminAccountId());
        int second = gradePort.returnToTeacher(courseId, RETURN_REASON, adminAccountId());

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        logGradeIds.add(g.getId());
        assertThat(gradeChangeLogRepository.findAll().stream()
                .filter(l -> g.getId().equals(l.getGradeId()))).hasSize(1);
    }

    @Test
    void returnToTeacher_shortReason_rejected() {
        assertThatThrownBy(() -> gradePort.returnToTeacher(courseId, "太短", adminAccountId()))
                .isInstanceOfSatisfying(BusinessException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PARAM_INVALID));
    }

    @Test
    void teacherCanContinueEditingAfterReturn() {
        Grade g = insertGrade(925015L, 925005L);
        when(enrollmentApi.isActive(anyLong(), eq(courseId))).thenReturn(true);
        batchSave(g, "70");
        publishViaJdbc(g);
        gradePort.returnToTeacher(courseId, RETURN_REASON, adminAccountId());

        // 回退后教师继续修改:乐观锁版本链路不被绕过
        Grade reverted = gradeRepository.findById(g.getId()).orElseThrow();
        batchSaveViaItem(reverted, new BatchGradeItem(String.valueOf(reverted.getId()),
                new BigDecimal("83"), null, reverted.getUpdatedAt()), teacherUser);

        Grade saved = gradeRepository.findById(g.getId()).orElseThrow();
        assertThat(saved.getScore()).isEqualByComparingTo("83");
        assertThat(saved.getPublishedAt()).isNull();
        logGradeIds.add(g.getId());
    }

    private void batchSave(Grade grade, String scoreOrStatus) {
        BatchGradeItem item;
        if ("缺考".equals(scoreOrStatus) || "缓考".equals(scoreOrStatus)) {
            item = new BatchGradeItem(String.valueOf(grade.getId()), null, scoreOrStatus,
                    grade.getUpdatedAt());
        } else {
            item = new BatchGradeItem(String.valueOf(grade.getId()), new BigDecimal(scoreOrStatus),
                    null, grade.getUpdatedAt());
        }
        batchSaveViaItem(grade, item, teacherUser);
    }

    private void batchSaveViaItem(Grade grade, BatchGradeItem item, CurrentUserDto user) {
        gradeService.batchSave(courseId, new BatchGradeRequest(List.of(item)), user);
    }

    /** 模拟发布动作:置 published_at(发布接口细节由 GradePublishTest 覆盖) */
    private void publishViaJdbc(Grade grade) {
        jdbcTemplate.update("UPDATE grade SET published_at = NOW() WHERE id = ?", grade.getId());
    }

    private long adminAccountId() {
        return accountRepository.findByUsername("admin_e13").orElseThrow().getId();
    }

    private Grade insertGrade(long enrollmentId, long studentId) {
        Grade grade = new Grade();
        grade.setEnrollmentId(enrollmentId);
        grade.setStudentId(studentId);
        grade.setCourseId(courseId);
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
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"成绩返回课程\",\"credits\":3.0"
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
