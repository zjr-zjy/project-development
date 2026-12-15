package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.internal.model.Teacher;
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
 * B-05 教师 CRUD 与查询自测:新增联动账户、工号唯一性、组合筛选分页、
 * 工号不可修改、脱敏展示、越权拒绝、参数校验。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TeacherAdminTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    private final List<String> createdTeacherNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    /** 01 计算机学院主键(V7001 迁移种子,CollegeDto.id 为字符串契约),B-12 归属校验用 */
    private String csCollegeId;

    @BeforeEach
    void setUp() throws Exception {
        createdTeacherNos.clear();
        createdUsernames.clear();
        csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        createAccount("admin_b05", "12345678a", Role.ADMIN, 1);
        adminSession = login("admin_b05", "12345678a");
    }

    @AfterEach
    void cleanup() {
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_b05").ifPresent(accountRepository::delete);
    }

    @Test
    void createTeacher_linksAccountInTransaction() throws Exception {
        String teacherNo = "T0101032020901";
        createdTeacherNos.add(teacherNo);
        createdUsernames.add(teacherNo);
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(teacherNo, "王老师", "男", "副教授",
                                "计算机网络方向", "13811002111", "wang@school.edu"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isString())
                .andReturn();

        long teacherId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        UserAccount account = accountRepository.findByUsername(teacherNo).orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.TEACHER);
        assertThat(account.getRefId()).isEqualTo(teacherId);
        assertThat(account.getStatus()).isEqualTo(1);
    }

    @Test
    void createTeacher_duplicateNo_returns3001() throws Exception {
        createTeacher("T0101032020902", "李老师");
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("T0101032020902", "李老师二", "女", "讲师", "", "", ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(3001))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void createTeacher_paramInvalid_returns9000() throws Exception {
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("T0101032020903", "", "男", "", "", "", ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000))
                .andExpect(jsonPath("$.data.name").isNotEmpty());
    }

    @Test
    void listTeachers_filtersPaginationAndMasking() throws Exception {
        createTeacher("T0101032020904", "张 filtrA", "13822003111", "a@school.edu");
        createTeacher("T0101032020905", "刘 filtrB", "13922003222", "b@school.edu");
        // B-12:工号须与归属学院位一致,统一 14 位新格式(T+学院号2+专业号4+年份4+流水3)
        createTeacher("T0101032020907", " filtrA陈", "13722003333", "c@school.edu");

        mockMvc.perform(get("/api/teachers")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("department", "计算机学院")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].phoneMasked").value("138****3111"))
                .andExpect(jsonPath("$.data.items[0].emailMasked").value("a***@school.edu"))
                .andExpect(jsonPath("$.data.items[0].status").value("在职"))
                // B-12:列表返回归属学院名
                .andExpect(jsonPath("$.data.items[0].collegeName").value("计算机学院"));

        mockMvc.perform(get("/api/teachers")
                        .session(adminSession)
                        .param("teacherNo", "T0101032020904")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("张 filtrA"));

        // E-16 走查拍板:院系/职称为中文模糊查询(部分片段命中;姓名条件隔离其他造数)
        mockMvc.perform(get("/api/teachers")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("department", "计算机")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        mockMvc.perform(get("/api/teachers")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("title", "讲")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    void updateTeacher_ignoresTeacherNoChange() throws Exception {
        String teacherNo = "T0101032020906";
        createTeacher(teacherNo, "赵老师");

        Teacher before = teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(teacherNo)).findFirst().orElseThrow();

        // B-12:编辑可调学院归属(02 经济学院),department 由服务端按学院名落库
        String econCollegeId = collegeApi.listAll().stream()
                .filter(c -> "02".equals(c.collegeNo())).findFirst().orElseThrow().id();
        mockMvc.perform(put("/api/teachers/" + before.getId())
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teacherNo\":\"T9999999\",\"name\":\"赵老师二\",\"gender\":\"男\","
                                + "\"title\":\"教授\",\"collegeId\":" + econCollegeId
                                + ",\"qualification\":\"大数据方向\","
                                + "\"phone\":\"13633004111\",\"email\":\"zhao@school.edu\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        Teacher after = teacherRepository.findById(before.getId()).orElseThrow();
        assertThat(after.getTeacherNo()).isEqualTo(teacherNo);
        assertThat(after.getName()).isEqualTo("赵老师二");
        assertThat(after.getDepartment()).isEqualTo("经济学院");
        assertThat(String.valueOf(after.getCollegeId())).isEqualTo(econCollegeId);
        assertThat(after.getTitle()).isEqualTo("教授");
    }

    @Test
    void teacherRole_forbiddenOnTeacherAdmin() throws Exception {
        createAccount("tea_b05", "12345678a", Role.TEACHER, 1);
        MockHttpSession session = login("tea_b05", "12345678a");
        mockMvc.perform(get("/api/teachers")
                        .session(session)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void createTeacher_collegeRequiredAndConsistent() throws Exception {
        // B-12:collegeId 缺失 → 9000
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teacherNo\":\"T0101032020908\",\"name\":\"归属甲\",\"gender\":\"男\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                // @NotNull 校验由全局处理器返回统一文案"参数校验失败",字段级消息不出现在 $.message
                .andExpect(jsonPath("$.code").value(9000));
        // B-12:collegeId 不存在 → 9000
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBodyWithCollege("T0101032020908", "归属乙", "男", "99999", "", "", ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("学院不存在")));
        // B-12:工号学院位与归属学院不一致(T0201032020901 是 02 学院位号,归属 01) → 9000
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBodyWithCollege("T0201032020901", "归属丙", "男", String.valueOf(csCollegeId), "", "", ""))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("学院号")));
        // 全部未写入
        assertThat(teacherRepository.findAll().stream()
                .filter(t -> List.of("T0101032020908", "T0201032020901").contains(t.getTeacherNo())).count()).isZero();
    }

    private String createBodyWithCollege(String teacherNo, String name, String gender,
                                         String collegeId, String qualification, String phone, String email) {
        return "{\"teacherNo\":\"" + teacherNo + "\",\"name\":\"" + name + "\",\"gender\":\"" + gender
                + "\",\"title\":\"\",\"collegeId\":" + collegeId + ",\"qualification\":\""
                + qualification + "\",\"phone\":\"" + phone + "\",\"email\":\"" + email + "\"}";
    }

    private String createBody(String teacherNo, String name, String gender, String title,
                              String qualification, String phone, String email) {
        return "{\"teacherNo\":\"" + teacherNo + "\",\"name\":\"" + name + "\",\"gender\":\"" + gender
                + "\",\"title\":\"" + title + "\",\"collegeId\":" + csCollegeId + ",\"qualification\":\""
                + qualification + "\",\"phone\":\"" + phone + "\",\"email\":\"" + email + "\"}";
    }

    private void createTeacher(String teacherNo, String name) throws Exception {
        createTeacher(teacherNo, name, "", "");
    }

    private void createTeacher(String teacherNo, String name, String phone, String email) throws Exception {
        createdTeacherNos.add(teacherNo);
        mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(teacherNo, name, "男", "讲师", "", phone, email))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdUsernames.add(teacherNo);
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
