package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.SemesterApi;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import com.fjut.jw.student.internal.repository.SemesterRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-09 主数据自测:V7001 迁移与种子清单一致性(30 专业含教育部代码逐项对照)、
 * 学院/专业/学期 CRUD、编号规则校验、当前学期唯一切换、删除保护、越权拒绝、公开 API 冒烟。
 */
@SpringBootTest
@AutoConfigureMockMvc
class MasterDataAdminTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CollegeRepository collegeRepository;

    @Autowired
    private MajorRepository majorRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private MajorApi majorApi;

    @Autowired
    private SemesterApi semesterApi;

    /** 测试期间新建的学院/专业/学期号,AfterEach 清理;种子数据(00/01/02/03 与 30 专业)不动 */
    private final List<String> createdCollegeNos = new ArrayList<>();
    private final List<String> createdMajorNos = new ArrayList<>();
    private final List<String> createdSemesterCodes = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private MockHttpSession studentSession;

    @BeforeEach
    void setUp() throws Exception {
        createdCollegeNos.clear();
        createdMajorNos.clear();
        createdSemesterCodes.clear();
        createdUsernames.clear();
        createAccount("admin_b09", Role.ADMIN, 1);
        createAccount("student_b09", Role.STUDENT, 999999);
        adminSession = login("admin_b09");
        studentSession = login("student_b09");
    }

    @AfterEach
    void cleanup() {
        createdSemesterCodes.forEach(code -> semesterRepository.findBySemesterCode(code)
                .ifPresent(semesterRepository::delete));
        createdMajorNos.forEach(no -> majorRepository.findByMajorNo(no)
                .ifPresent(majorRepository::delete));
        createdCollegeNos.forEach(no -> collegeRepository.findByCollegeNo(no)
                .ifPresent(collegeRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    @Test
    void v7001_seeds_matchTaskbookCatalog() {
        Integer migrated = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '7001' AND success = 1",
                Integer.class);
        assertThat(migrated).isEqualTo(1);
        // 4 学院:00 校级教务处哨兵行 + 01 计算机/02 经济/03 外语
        assertThat(collegeRepository.findAll()).hasSize(4);
        assertThat(collegeApi.getByNo("00").name()).isEqualTo("校级教务处");
        assertThat(collegeApi.getByNo("00").type()).isEqualTo("教务处");
        assertThat(collegeApi.getByNo("01").name()).isEqualTo("计算机学院");
        assertThat(collegeApi.getByNo("02").name()).isEqualTo("经济学院");
        assertThat(collegeApi.getByNo("03").name()).isEqualTo("外语学院");
        // 30 专业与《学校开设专业及专业号》定稿逐项一致(专业号/名称/教育部代码)
        String[][] expected = {
                {"0101", "计算机科学与技术", "080901"},
                {"0102", "软件工程", "080902"},
                {"0103", "网络工程", "080903"},
                {"0104", "物联网工程", "080905"},
                {"0105", "数字媒体技术", "080906"},
                {"0106", "数据科学与大数据技术", "080910T"},
                {"0107", "智能科学与技术", "080907T"},
                {"0108", "信息安全", "080904K"},
                {"0109", "人工智能", "080717T"},
                {"0110", "信息与计算科学", "070102"},
                {"0201", "经济学", "020101K"},
                {"0202", "经济统计学", "020102"},
                {"0203", "数字经济", "020109T"},
                {"0204", "财政学", "020201K"},
                {"0205", "税收学", "020202"},
                {"0206", "金融学", "020301K"},
                {"0207", "金融工程", "020302"},
                {"0208", "保险学", "020303"},
                {"0209", "投资学", "020304"},
                {"0210", "国际经济与贸易", "020401"},
                {"0301", "英语", "050201"},
                {"0302", "俄语", "050202"},
                {"0303", "德语", "050203"},
                {"0304", "法语", "050204"},
                {"0305", "西班牙语", "050205"},
                {"0306", "葡萄牙语", "050206"},
                {"0307", "日语", "050207"},
                {"0308", "朝鲜语", "050209"},
                {"0309", "翻译", "050261T"},
                {"0310", "商务英语", "050262T"}
        };
        assertThat(majorApi.listAll()).hasSize(30);
        for (String[] row : expected) {
            var dto = majorApi.getByNo(row[0]);
            assertThat(dto).as("专业 %s", row[0]).isNotNull();
            assertThat(dto.name()).isEqualTo(row[1]);
            assertThat(dto.moeCode()).isEqualTo(row[2]);
            assertThat(dto.collegeNo()).isEqualTo(row[0].substring(0, 2));
        }
        assertThat(majorApi.listByCollegeNo("01")).hasSize(10);
        assertThat(majorApi.listByCollegeNo("02")).hasSize(10);
        assertThat(majorApi.listByCollegeNo("03")).hasSize(10);
    }

    @Test
    void createCollege_duplicateNo_returns2007() throws Exception {
        createCollege("99", "测试学院");
        mockMvc.perform(post("/api/colleges").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"collegeNo\":\"99\",\"name\":\"测试学院二\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2007));
    }

    @Test
    void createCollege_invalidNo_returns9000() throws Exception {
        mockMvc.perform(post("/api/colleges").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"collegeNo\":\"1A\",\"name\":\"格式非法学院\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
    }

    @Test
    void updateCollege_renamesOnly() throws Exception {
        long id = createCollege("98", "测试学院甲");
        mockMvc.perform(put("/api/colleges/" + id).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"name\":\"测试学院乙\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        var dto = collegeRepository.findById(id).orElseThrow();
        assertThat(dto.getName()).isEqualTo("测试学院乙");
        assertThat(dto.getCollegeNo()).isEqualTo("98");
    }

    @Test
    void deleteCollege_sentinelAndReferenced_returns2008() throws Exception {
        // 00 校级教务处哨兵行不可删除
        long sentinelId = collegeRepository.findByCollegeNo("00").orElseThrow().getId();
        mockMvc.perform(delete("/api/colleges/" + sentinelId).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2008));
        // 01 计算机学院被专业引用,不可删除
        long referencedId = collegeRepository.findByCollegeNo("01").orElseThrow().getId();
        mockMvc.perform(delete("/api/colleges/" + referencedId).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2008));
        // 未被引用的新建学院可删除
        long freeId = createCollege("97", "可删学院");
        mockMvc.perform(delete("/api/colleges/" + freeId).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(collegeRepository.findById(freeId)).isEmpty();
    }

    @Test
    void createMajor_prefixMismatch_returns2010() throws Exception {
        // 0299 前两位(02)与所属学院(01 计算机学院)不一致
        long collegeId = collegeRepository.findByCollegeNo("01").orElseThrow().getId();
        mockMvc.perform(post("/api/majors").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"majorNo\":\"0299\",\"name\":\"错归口专业\",\"moeCode\":\"099999\"," +
                                "\"collegeId\":" + collegeId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2010));
    }

    @Test
    void createMajor_duplicateNoOrMoeCode_rejected() throws Exception {
        long collegeId = collegeRepository.findByCollegeNo("01").orElseThrow().getId();
        mockMvc.perform(post("/api/majors").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"majorNo\":\"0101\",\"name\":\"重复专业号\",\"moeCode\":\"099998\"," +
                                "\"collegeId\":" + collegeId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2009));
        mockMvc.perform(post("/api/majors").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"majorNo\":\"0199\",\"name\":\"重复教育部代码\",\"moeCode\":\"080901\"," +
                                "\"collegeId\":" + collegeId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2011));
    }

    @Test
    void majorCrud_createUpdateDelete_success() throws Exception {
        long collegeId = collegeRepository.findByCollegeNo("01").orElseThrow().getId();
        // 新建 0199(合法前缀 01)
        MvcResult created = mockMvc.perform(post("/api/majors").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"majorNo\":\"0199\",\"name\":\"测试专业\",\"moeCode\":\"099997\"," +
                                "\"collegeId\":" + collegeId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long majorId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                created.getResponse().getContentAsString(), "$.data.id"));
        // 编辑名称与教育部代码
        mockMvc.perform(put("/api/majors/" + majorId).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"name\":\"测试专业改名\",\"moeCode\":\"099996\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        mockMvc.perform(get("/api/majors/" + majorId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("测试专业改名"))
                .andExpect(jsonPath("$.data.moeCode").value("099996"))
                .andExpect(jsonPath("$.data.collegeNo").value("01"))
                .andExpect(jsonPath("$.data.collegeName").value("计算机学院"));
        // 删除成功
        mockMvc.perform(delete("/api/majors/" + majorId).session(adminSession).with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(majorRepository.findById(majorId)).isEmpty();
    }

    @Test
    void createSemester_invalidDatesOrExamWeek_returns2013() throws Exception {
        // 结束日期不晚于开始日期
        mockMvc.perform(post("/api/semesters").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"semesterCode\":\"2098-2099-1\",\"name\":\"日期非法学期\"," +
                                "\"startDate\":\"2098-09-01\",\"endDate\":\"2098-09-01\"," +
                                "\"teachingWeeks\":16,\"examStartWeek\":17,\"isCurrent\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2013));
        // 考试周起始未在教学周之后
        mockMvc.perform(post("/api/semesters").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"semesterCode\":\"2098-2099-1\",\"name\":\"考试周非法学期\"," +
                                "\"startDate\":\"2098-09-01\",\"endDate\":\"2099-01-15\"," +
                                "\"teachingWeeks\":16,\"examStartWeek\":16,\"isCurrent\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2013));
    }

    @Test
    void createSemester_duplicateCode_returns2012() throws Exception {
        createSemester("2097-2098-1", "2097-2098学年 第1学期", false);
        mockMvc.perform(post("/api/semesters").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"semesterCode\":\"2097-2098-1\",\"name\":\"重复学期码\"," +
                                "\"startDate\":\"2097-09-01\",\"endDate\":\"2098-01-15\"," +
                                "\"teachingWeeks\":16,\"examStartWeek\":17,\"isCurrent\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2012));
    }

    @Test
    void semester_currentFlagSwitchesExclusively() throws Exception {
        createSemester("2096-2097-1", "2096-2097学年 第1学期", true);
        createSemester("2096-2097-2", "2096-2097学年 第2学期", true);
        var first = semesterRepository.findBySemesterCode("2096-2097-1").orElseThrow();
        var second = semesterRepository.findBySemesterCode("2096-2097-2").orElseThrow();
        assertThat(first.isCurrent()).isFalse();
        assertThat(second.isCurrent()).isTrue();
        // 公开 API:当前学期指向后者
        assertThat(semesterApi.getCurrent().semesterCode()).isEqualTo("2096-2097-2");
        assertThat(semesterApi.getByCode("2096-2097-1").teachingWeeks()).isEqualTo(16);
        // 当前学期不可删除
        mockMvc.perform(delete("/api/semesters/" + second.getId()).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2014));
        // 非当前学期可删除
        mockMvc.perform(delete("/api/semesters/" + first.getId()).session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(semesterRepository.findById(first.getId())).isEmpty();
    }

    @Test
    void semester_updateSwitchesCurrent() throws Exception {
        createSemester("2095-2096-1", "2095-2096学年 第1学期", true);
        createSemester("2095-2096-2", "2095-2096学年 第2学期", false);
        long secondId = semesterRepository.findBySemesterCode("2095-2096-2").orElseThrow().getId();
        mockMvc.perform(put("/api/semesters/" + secondId).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"name\":\"2095-2096学年 第2学期(当前)\"," +
                                "\"startDate\":\"2096-02-20\",\"endDate\":\"2096-07-05\"," +
                                "\"teachingWeeks\":16,\"examStartWeek\":17," +
                                "\"breakWeeks\":\"10,11\",\"isCurrent\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(semesterRepository.findBySemesterCode("2095-2096-1").orElseThrow().isCurrent()).isFalse();
        var updated = semesterRepository.findBySemesterCode("2095-2096-2").orElseThrow();
        assertThat(updated.isCurrent()).isTrue();
        assertThat(updated.getBreakWeeks()).isEqualTo("10,11");
    }

    @Test
    void studentAccess_forbidden() throws Exception {
        mockMvc.perform(get("/api/colleges").session(studentSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/majors").session(studentSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/semesters").session(studentSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminList_withFilter_returnsPaged() throws Exception {
        mockMvc.perform(get("/api/colleges").session(adminSession)
                        .param("collegeNo", "01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].collegeNo").value("01"))
                .andExpect(jsonPath("$.data.items[0].name").value("计算机学院"));
        mockMvc.perform(get("/api/majors").session(adminSession)
                        .param("collegeNo", "03").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(10))
                .andExpect(jsonPath("$.data.items[0].majorNo").value("0301"));
    }

    // ---------- 辅助 ----------

    /** 新建学院并登记清理;返回主键 */
    private long createCollege(String no, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/colleges").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"collegeNo\":\"" + no + "\",\"name\":\"" + name + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        createdCollegeNos.add(no);
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
    }

    /** 新建学期并登记清理 */
    private void createSemester(String code, String name, boolean current) throws Exception {
        mockMvc.perform(post("/api/semesters").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"semesterCode\":\"" + code + "\",\"name\":\"" + name + "\"," +
                                "\"startDate\":\"" + code.substring(0, 4) + "-09-01\"," +
                                "\"endDate\":\"" + (Integer.parseInt(code.substring(0, 4)) + 1) + "-01-15\"," +
                                "\"teachingWeeks\":16,\"examStartWeek\":17,\"isCurrent\":" + current + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdSemesterCodes.add(code);
    }

    private void createAccount(String username, Role role, long refId) {
        createdUsernames.add(username);
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("12345678a"));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"12345678a\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
