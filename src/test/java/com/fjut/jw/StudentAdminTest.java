package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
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
 * B-02 学生 CRUD 与查询自测:新增联动账户、唯一性、组合筛选分页、
 * 学号不可修改、脱敏展示、越权拒绝、参数校验。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentAdminTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    /** 01 计算机学院(B-12 教师造数归属,CollegeDto.id 为字符串契约) */
    private String csCollegeId;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        createdStudentNos.clear();
        createdUsernames.clear();
        UserAccount admin = createAccount("admin_b02", "12345678a", Role.ADMIN, 1);
        adminSession = login("admin_b02", "12345678a");
        assertThat(admin).isNotNull();
    }

    @AfterEach
    void cleanup() {
        createdStudentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(studentRepository::delete));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_b02").ifPresent(accountRepository::delete);
    }

    @Test
    void createStudent_linksAccountInTransaction() throws Exception {
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),回读生成学号登记清理列表
        MvcResult result = mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNo\":\"\",\"name\":\"张一\",\"gender\":\"男\",\"className\":\"网工2401\",\"major\":\"网络工程\","
                                + "\"gradeYear\":2024,\"phone\":\"13800001234\",\"email\":\"zhang1@example.com\""
                                + ",\"enrollDate\":\"2024-09-01\",\"collegeNo\":\"01\",\"majorNo\":\"0103\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andReturn();

        long studentId = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        String studentNo = studentRepository.findById(studentId).orElseThrow().getStudentNo();
        createdStudentNos.add(studentNo);
        createdUsernames.add(studentNo);
        // 账户联动:用户名=学号、角色 STUDENT、refId=学生主键
        UserAccount account = accountRepository.findByUsername(studentNo).orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.STUDENT);
        assertThat(account.getRefId()).isEqualTo(studentId);
        assertThat(account.getStatus()).isEqualTo(1);
    }

    @Test
    void createStudent_duplicateNo_returns2001() throws Exception {
        String studentNo = createStudent("张二");
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody(studentNo, "张二二", "女", "网工2402", "网络工程", 2024,
                                "", "", "2024-09-01"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2001))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void createStudent_paramInvalid_returns9000() throws Exception {
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createBody("2024010103", "", "男", "网工2401", "网络工程", 2024,
                                "", "", "2024-09-01"))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000))
                .andExpect(jsonPath("$.data.name").isNotEmpty());
    }

    @Test
    void listStudents_filtersPaginationAndMasking() throws Exception {
        String no1 = createStudent("李 filtrA", "13800002111", "a@school.edu");
        createStudent("王 filtrB", "13900002222", "b@school.edu");
        createStudent(" filtrA赵", "13700002333", "c@school.edu");

        // 姓名模糊 + 班级精确:命中 2 条
        mockMvc.perform(get("/api/students")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("className", "网工2401")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                // 脱敏:前3后4;items 按 id 升序,首条为最先建档的李 filtrA
                .andExpect(jsonPath("$.data.items[0].phoneMasked").value("138****2111"))
                .andExpect(jsonPath("$.data.items[0].emailMasked").value("a***@school.edu"));

        // 学号精确筛选
        mockMvc.perform(get("/api/students")
                        .session(adminSession)
                        .param("studentNo", no1)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("李 filtrA"))
                .andExpect(jsonPath("$.data.items[0].phoneMasked").value("138****2111"))
                .andExpect(jsonPath("$.data.items[0].emailMasked").value("a***@school.edu"));

        // E-16 走查拍板:班级/专业为中文模糊查询(部分片段命中;姓名条件隔离其他造数)
        mockMvc.perform(get("/api/students")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("className", "网工")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        mockMvc.perform(get("/api/students")
                        .session(adminSession)
                        .param("name", "filtrA")
                        .param("major", "网络")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        // size 上限 100
        mockMvc.perform(get("/api/students")
                        .session(adminSession)
                        .param("page", "1")
                        .param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void updateStudent_ignoresStudentNoChange() throws Exception {
        String studentNo = createStudent("钱五");

        Student before = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(studentNo)).findFirst().orElseThrow();

        // 请求体携带 studentNo(应为未知字段被忽略),更新其余字段
        mockMvc.perform(put("/api/students/" + before.getId())
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNo\":\"9999999999\",\"name\":\"钱五五\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2409\",\"major\":\"物联网工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"13600004111\",\"email\":\"q5@example.com\",\"enrollDate\":\"2024-09-01\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        Student after = studentRepository.findById(before.getId()).orElseThrow();
        // 学号不变(2002 语义:忽略变更)
        assertThat(after.getStudentNo()).isEqualTo(studentNo);
        assertThat(after.getName()).isEqualTo("钱五五");
        assertThat(after.getClassName()).isEqualTo("网工2409");
        assertThat(after.getMajor()).isEqualTo("物联网工程");
    }

    @Test
    void studentRole_forbiddenOnStudentAdmin() throws Exception {
        createAccount("stu_b02", "12345678a", Role.STUDENT, 1);
        MockHttpSession session = login("stu_b02", "12345678a");
        mockMvc.perform(get("/api/students")
                        .session(session)
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    private String createBody(String studentNo, String name, String gender, String className,
                              String major, int gradeYear, String phone, String email, String enrollDate) {
        return "{\"studentNo\":\"" + studentNo + "\",\"name\":\"" + name + "\",\"gender\":\"" + gender
                + "\",\"className\":\"" + className + "\",\"major\":\"" + major + "\",\"gradeYear\":" + gradeYear
                + ",\"phone\":\"" + phone + "\",\"email\":\"" + email + "\",\"enrollDate\":\"" + enrollDate + "\"}";
    }

    /** 纯造数:不传学号由后端自动生成,回读生成学号登记清理列表并返回(后续查询/编辑用) */
    private String createStudent(String name, String phone, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNo\":\"\",\"name\":\"" + name + "\",\"gender\":\"男\",\"className\":\"网工2401\",\"major\":\"网络工程\","
                                + "\"gradeYear\":2024,\"phone\":\"" + phone + "\",\"email\":\"" + email + "\""
                                + ",\"enrollDate\":\"2024-09-01\",\"collegeNo\":\"01\",\"majorNo\":\"0103\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        createdStudentNos.add(generatedNo);
        createdUsernames.add(generatedNo);
        return generatedNo;
    }

    private String createStudent(String name) throws Exception {
        return createStudent(name, "", "");
    }

    private UserAccount createAccount(String username, String password, Role role, Integer status) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(password));
        account.setRole(role);
        account.setStatus(status);
        UserAccount saved = accountRepository.save(account);
        createdUsernames.add(username);
        return saved;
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
