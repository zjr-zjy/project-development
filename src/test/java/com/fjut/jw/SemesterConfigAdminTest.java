package com.fjut.jw;

import com.fjut.jw.course.internal.repository.SemesterConfigRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Semester;
import com.fjut.jw.student.internal.repository.SemesterRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-09 学期配置自测:默认 10 节映射(5 大节 x 2 小节)与详情合并视图(学期起止/周数/考试周/停课周
 * +节次时间,课表渲染一次取全)、创建校验(主数据缺失 4012/重复 9000/映射非法 9000)、
 * 编辑与物理删除(缺失 4012)、学生查详情可渲染而管理端点 403、主数据被删后详情 4012。
 * 测试学期码使用 2099-2098-x 专用段,前后双向清理,保证幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SemesterConfigAdminTest {

    /** 测试专用学期码(与 B 主数据测试隔离) */
    private static final String SEMESTER_A = "2099-2098-9";
    private static final String SEMESTER_B = "2099-2098-8";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private SemesterConfigRepository semesterConfigRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        semesterConfigRepository.deleteAll();
        cleanupMasterData();
        createdUsernames.clear();
        createMasterData(SEMESTER_A);
        createMasterData(SEMESTER_B);
        createAccount("admin_c09", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_c09", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        semesterConfigRepository.deleteAll();
        cleanupMasterData();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c09").ifPresent(accountRepository::delete);
    }

    private void createMasterData(String semesterCode) {
        Semester semester = new Semester();
        semester.setSemesterCode(semesterCode);
        semester.setName(semesterCode + " 测试学期");
        semester.setStartDate(LocalDate.of(2099, 9, 1));
        semester.setEndDate(LocalDate.of(2100, 1, 18));
        semester.setTeachingWeeks(16);
        semester.setExamStartWeek(17);
        semester.setBreakWeeks("10,11");
        semester.setCurrent(false);
        semesterRepository.save(semester);
    }

    private void cleanupMasterData() {
        semesterRepository.findBySemesterCode(SEMESTER_A).ifPresent(semesterRepository::delete);
        semesterRepository.findBySemesterCode(SEMESTER_B).ifPresent(semesterRepository::delete);
    }

    /** 新增默认配置:未携带映射用默认 10 节;详情合并学期主数据,节次升序可供课表渲染 */
    @Test
    void create_defaultSections_detailMergesMaster() throws Exception {
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.semesterCode").value(SEMESTER_A))
                .andExpect(jsonPath("$.data.name").value(SEMESTER_A + " 测试学期"))
                .andExpect(jsonPath("$.data.startDate").value("2099-09-01"))
                .andExpect(jsonPath("$.data.endDate").value("2100-01-18"))
                .andExpect(jsonPath("$.data.teachingWeeks").value(16))
                .andExpect(jsonPath("$.data.examStartWeek").value(17))
                .andExpect(jsonPath("$.data.breakWeeks").value("10,11"))
                .andExpect(jsonPath("$.data.current").value(false))
                .andExpect(jsonPath("$.data.sections.length()").value(10))
                .andExpect(jsonPath("$.data.sections[0].no").value(1))
                .andExpect(jsonPath("$.data.sections[0].startTime").value("08:00"))
                .andExpect(jsonPath("$.data.sections[0].endTime").value("08:45"))
                .andExpect(jsonPath("$.data.sections[4].no").value(5))
                .andExpect(jsonPath("$.data.sections[4].startTime").value("14:00"))
                .andExpect(jsonPath("$.data.sections[9].no").value(10))
                .andExpect(jsonPath("$.data.sections[9].endTime").value("20:40"));

        // 列表仅管理员可见,返回配置行自身字段
        mockMvc.perform(get("/api/semester-configs").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].semesterCode").value(SEMESTER_A))
                .andExpect(jsonPath("$.data.items[0].sections.length()").value(10));
    }

    /** 创建校验:主数据缺失 4012、重复 9000、自定义映射生效、映射非法 9000(空/超 10 节/号不连续/格式错/倒序/重叠) */
    @Test
    void create_validations_masterMissing_duplicate_invalidSections() throws Exception {
        // 学期主数据缺失 4012(引导先维护学期主数据)
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"2099-2098-7\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(4012));

        // 正常创建(自定义 4 节映射)
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\",\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"08:30\",\"endTime\":\"09:30\"},"
                                + "{\"no\":2,\"startTime\":\"09:40\",\"endTime\":\"10:40\"},"
                                + "{\"no\":3,\"startTime\":\"14:00\",\"endTime\":\"15:00\"},"
                                + "{\"no\":4,\"startTime\":\"15:10\",\"endTime\":\"16:10\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(adminSession))
                .andExpect(jsonPath("$.data.sections.length()").value(4))
                .andExpect(jsonPath("$.data.sections[0].startTime").value("08:30"))
                .andExpect(jsonPath("$.data.sections[3].endTime").value("16:10"));

        // 重复创建 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 映射为空 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":[]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 超过 10 节 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"08:00\",\"endTime\":\"08:45\"},"
                                + "{\"no\":2,\"startTime\":\"09:00\",\"endTime\":\"09:45\"},"
                                + "{\"no\":3,\"startTime\":\"10:00\",\"endTime\":\"10:45\"},"
                                + "{\"no\":4,\"startTime\":\"11:00\",\"endTime\":\"11:45\"},"
                                + "{\"no\":5,\"startTime\":\"12:00\",\"endTime\":\"12:45\"},"
                                + "{\"no\":6,\"startTime\":\"13:00\",\"endTime\":\"13:45\"},"
                                + "{\"no\":7,\"startTime\":\"14:00\",\"endTime\":\"14:45\"},"
                                + "{\"no\":8,\"startTime\":\"15:00\",\"endTime\":\"15:45\"},"
                                + "{\"no\":9,\"startTime\":\"16:00\",\"endTime\":\"16:45\"},"
                                + "{\"no\":10,\"startTime\":\"17:00\",\"endTime\":\"17:45\"},"
                                + "{\"no\":11,\"startTime\":\"18:00\",\"endTime\":\"18:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 节次号不从 1 起连续递增 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":["
                                + "{\"no\":2,\"startTime\":\"08:00\",\"endTime\":\"08:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 时间格式非 HH:mm 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"8:00\",\"endTime\":\"08:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 结束不晚于开始 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"08:45\",\"endTime\":\"08:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 相邻节次重叠 9000
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\",\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"08:00\",\"endTime\":\"09:00\"},"
                                + "{\"no\":2,\"startTime\":\"08:50\",\"endTime\":\"09:40\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
    }

    /** 编辑与删除:更新映射生效、缺失 4012、删除后详情 4012、未配置学期详情 4012 */
    @Test
    void update_delete_missingConfig_4012() throws Exception {
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        // 编辑映射
        mockMvc.perform(put("/api/semester-configs/" + SEMESTER_A).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionTimes\":["
                                + "{\"no\":1,\"startTime\":\"08:00\",\"endTime\":\"09:40\"},"
                                + "{\"no\":2,\"startTime\":\"10:00\",\"endTime\":\"11:40\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(adminSession))
                .andExpect(jsonPath("$.data.sections.length()").value(2))
                .andExpect(jsonPath("$.data.sections[0].endTime").value("09:40"));

        // 编辑缺失配置 4012
        mockMvc.perform(put("/api/semester-configs/" + SEMESTER_B).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionTimes\":[{\"no\":1,\"startTime\":\"08:00\",\"endTime\":\"08:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4012));

        // 未配置学期详情 4012
        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_B).session(adminSession))
                .andExpect(jsonPath("$.code").value(4012));

        // 删除后详情 4012;重复删除 4012
        mockMvc.perform(delete("/api/semester-configs/" + SEMESTER_A).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(adminSession))
                .andExpect(jsonPath("$.code").value(4012));

        mockMvc.perform(delete("/api/semester-configs/" + SEMESTER_A).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(4012));
    }

    /** 权限:学生查详情可渲染(200),列表/新增/编辑/删除 403 */
    @Test
    void roles_detailRenderable_adminMutationsForbidden() throws Exception {
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        createAccount("stu_c09", "Passw0rd", Role.STUDENT);
        MockHttpSession session = login("stu_c09", "Passw0rd");

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.sections.length()").value(10));

        mockMvc.perform(get("/api/semester-configs").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        mockMvc.perform(post("/api/semester-configs").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_B + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        mockMvc.perform(put("/api/semester-configs/" + SEMESTER_A).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sectionTimes\":[{\"no\":1,\"startTime\":\"08:00\",\"endTime\":\"08:45\"}]}")
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        mockMvc.perform(delete("/api/semester-configs/" + SEMESTER_A).session(session)
                        .with(csrf().asHeader()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    /** 学期主数据被删后配置成孤儿:详情 4012 引导重建主数据 */
    @Test
    void masterDeleted_thenDetail4012() throws Exception {
        mockMvc.perform(post("/api/semester-configs").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"semesterCode\":\"" + SEMESTER_A + "\"}")
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(0));

        semesterRepository.findBySemesterCode(SEMESTER_A).ifPresent(semesterRepository::delete);

        mockMvc.perform(get("/api/semester-configs/" + SEMESTER_A).session(adminSession))
                .andExpect(jsonPath("$.code").value(4012));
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
