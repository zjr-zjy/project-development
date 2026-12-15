package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.ports.EnrollmentStatsPort;
import com.fjut.jw.shared.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * L4 审查修复:补 4007 两分支测试覆盖——
 * ① EnrollmentStatsPort 调用异常返回 4007;② 统计有效人数超过容量(数据异常)返回 4007 且不写回。
 * 端口为 D-01 冻结签名的实现 Bean,此处以 @MockBean 注入故障行为。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseRecountFailureTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EnrollmentStatsPort enrollmentStatsPort;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS = List.of("CS921", "CS922");

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdUsernames.clear();
        createAccount("admin_c04f", "12345678a", Role.ADMIN, 1);
        adminSession = login("admin_c04f", "12345678a");
    }

    @AfterEach
    void cleanup() {
        createdCourseIds.forEach(courseRepository::deleteById);
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c04f").ifPresent(accountRepository::delete);
    }

    @Test
    void recount_portFailure_returns4007AndKeepsCount() throws Exception {
        long courseId = saveCourse("CS921", 30);
        when(enrollmentStatsPort.countActiveByCourse(courseId))
                .thenThrow(new RuntimeException("enrollment datasource unavailable"));

        mockMvc.perform(post("/api/courses/" + courseId + "/recount")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4007))
                .andExpect(jsonPath("$.message").value("选课人数重算失败,请稍后重试"));

        // 计数保持原值,不写回
        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isZero();
    }

    @Test
    void recount_overCapacity_returns4007AndKeepsCount() throws Exception {
        long courseId = saveCourse("CS922", 30);
        // 数据异常:统计人数超过容量
        when(enrollmentStatsPort.countActiveByCourse(courseId)).thenReturn(31L);

        mockMvc.perform(post("/api/courses/" + courseId + "/recount")
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4007))
                .andExpect(jsonPath("$.message").value("统计有效选课人数 31 超过容量 30,请检查选课数据"));

        // 计数保持原值,不写回
        assertThat(courseRepository.findById(courseId).orElseThrow().getSelectedCount()).isZero();
    }

    private long saveCourse(String courseNo, int capacity) {
        Course course = new Course();
        course.setCourseNo(courseNo);
        course.setName("重算失败课程");
        course.setCredits(new BigDecimal("3.0"));
        course.setHours(48);
        course.setCategory("必修");
        course.setSemester("2026-2027-1");
        course.setCapacity(capacity);
        course.setSelectedCount(0);
        course.setTeacherId(1L);
        course.setStatus("开放选课");
        course = courseRepository.save(course);
        createdCourseIds.add(course.getId());
        return course.getId();
    }

    private void createAccount(String username, String password, Role role, Integer status) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(status);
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
