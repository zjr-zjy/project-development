package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.internal.application.MajorBackfillService;
import com.fjut.jw.student.internal.model.College;
import com.fjut.jw.student.internal.model.Major;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.CollegeRepository;
import com.fjut.jw.student.internal.repository.MajorRepository;
import com.fjut.jw.student.internal.repository.StudentRepository;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-10 学籍关联扩展自测:V7004 迁移(关联列+延毕状态字典)、手工新增/编辑按学院号与专业号落关联、
 * 存量按 major 文本回填(成功率+失败清单+审计)、教师 college_id 列、StudentApi 按班级/专业/年级名册查询。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentAssociationTest {

    @Autowired
    private MockMvc mockMvc;

    /** 01 计算机学院(B-10 编号关联造数用,CollegeDto.id 为字符串契约) */
    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    private String csCollegeId;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private CollegeRepository collegeRepository;

    @Autowired
    private MajorRepository majorRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private StudentApi studentApi;

    @Autowired
    private MajorBackfillService backfillService;

    /** 本测试固定使用的学号(显式学号契约用例与直插行,前后清理,避免共享库残留影响重跑);
     *  直插行采用新格式 S+01+0103+2099+流水(流水 906~909 为本类专用,避免跨类冲突) */
    private static final String[] FIXED_STUDENT_NOS = {
            "S0101032024902", "S0101032024903",
            "S0101032099906", "S0101032099907", "S0101032099908", "S0101032099909"
    };
    private static final String FIXED_TEACHER_NO = "T0101032099003";

    private final List<String> createdUsernames = new ArrayList<>();
    /** API 造数自动生成的学号(前后清理) */
    private final List<String> createdStudentNos = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                    .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
        cleanFixed();
        createAccount("admin_b10", Role.ADMIN, 1);
        adminSession = login("admin_b10");
    }

    @AfterEach
    void cleanup() {
        cleanFixed();
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_b10").ifPresent(accountRepository::delete);
    }

    private void cleanFixed() {
        for (String studentNo : FIXED_STUDENT_NOS) {
            studentRepository.findAll().stream()
                    .filter(s -> s.getStudentNo().equals(studentNo))
                    .forEach(s -> {
                        accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                                .ifPresent(accountRepository::delete);
                        studentRepository.delete(s);
                    });
        }
        createdStudentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(s -> {
                    accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                            .ifPresent(accountRepository::delete);
                    studentRepository.delete(s);
                }));
        createdStudentNos.clear();
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(FIXED_TEACHER_NO))
                .forEach(teacherRepository::delete);
    }

    @Test
    void v7004_migration_addsNullableAssociationColumns() {
        Integer migrated = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '7004' AND success = 1",
                Integer.class);
        assertThat(migrated).isEqualTo(1);
        List<Map<String, Object>> studentCols = jdbcTemplate.queryForList(
                "SELECT COLUMN_NAME AS col, IS_NULLABLE AS nullable FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'student' "
                        + "AND COLUMN_NAME IN ('college_id','major_id')");
        assertThat(studentCols).hasSize(2)
                .allSatisfy(col -> {
                    assertThat(col.get("nullable")).isEqualTo("YES");
                });
        List<Map<String, Object>> teacherCols = jdbcTemplate.queryForList(
                "SELECT COLUMN_NAME AS col, IS_NULLABLE AS nullable FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'teacher' "
                        + "AND COLUMN_NAME = 'college_id'");
        assertThat(teacherCols).hasSize(1)
                .allSatisfy(col -> assertThat(col.get("nullable")).isEqualTo("YES"));
        // 延毕状态字典已放开(行为验证,规避 information_schema 编码差异):延毕行可直接写入,非法状态被 CHECK 约束拒绝
        jdbcTemplate.update("INSERT INTO student (student_no, name, gender, class_name, major, grade_year, status, enroll_date) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                "S0101032099906", "字典甲", "男", "测试班", "网络工程", 2024, "延毕", "2024-09-01");
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class, () ->
                jdbcTemplate.update("INSERT INTO student (student_no, name, gender, class_name, major, grade_year, status, enroll_date) "
                                + "VALUES (?,?,?,?,?,?,?,?)",
                        "S0101032099907", "字典乙", "男", "测试班", "网络工程", 2024, "不存在状态", "2024-09-01"));
    }

    @Test
    void createStudent_withCollegeAndMajorNo_setsAssociation() throws Exception {
        // 不传学号由后端自动生成(S+学院号+专业号+入学年份+流水),关联按编号落库契约不变
        MvcResult result = mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"\",\"name\":\"关联甲\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\","
                                + "\"collegeNo\":\"01\",\"majorNo\":\"0103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdStudentNos.add(studentRepository.findById(id).orElseThrow().getStudentNo());
        College college = collegeRepository.findByCollegeNo("01").orElseThrow();
        Major major = majorRepository.findByMajorNo("0103").orElseThrow();
        Student student = studentRepository.findById(id).orElseThrow();
        assertThat(student.getCollegeId()).isEqualTo(college.getId());
        assertThat(student.getMajorId()).isEqualTo(major.getId());
        // 专业文本与主数据保持一致
        assertThat(student.getMajor()).isEqualTo("网络工程");
    }

    @Test
    void createStudent_associationValidationErrors() throws Exception {
        // 专业号不存在 2015
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"S0101032024903\",\"name\":\"错专号\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\","
                                + "\"collegeNo\":\"01\",\"majorNo\":\"9999\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2015));
        // 学院号不存在 2016
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"S0101032024903\",\"name\":\"错院号\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\","
                                + "\"collegeNo\":\"88\",\"majorNo\":\"0103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2016));
        // 学院号与专业号不匹配 2017
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"S0101032024903\",\"name\":\"错归口\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\","
                                + "\"collegeNo\":\"02\",\"majorNo\":\"0103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2017));
        // 专业文本与专业号不一致 9000
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"S0101032024903\",\"name\":\"错文本\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                                + "\"className\":\"网工2401\",\"major\":\"经济学\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\","
                                + "\"collegeNo\":\"01\",\"majorNo\":\"0103\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(9000));
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032024903")).count()).isZero();
    }

    @Test
    void updateStudent_withMajorNo_relinksAssociation() throws Exception {
        // 先按旧口径建档(不落关联),编辑时补编号落关联
        mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"studentNo\":\"S0101032024902\",\"name\":\"关联乙\",\"gender\":\"女\","
                                + "\"className\":\"软工2401\",\"major\":\"软件工程\",\"gradeYear\":2024,"
                                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        long id = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032024902")).findFirst().orElseThrow().getId();
        Student before = studentRepository.findById(id).orElseThrow();
        assertThat(before.getMajorId()).isNull();
        mockMvc.perform(put("/api/students/" + id).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"name\":\"关联乙\",\"gender\":\"女\",\"className\":\"软工2401\","
                                + "\"major\":\"软件工程\",\"gradeYear\":2024,\"phone\":\"\",\"email\":\"\","
                                + "\"enrollDate\":\"2024-09-01\",\"collegeNo\":\"01\",\"majorNo\":\"0102\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        Student after = studentRepository.findById(id).orElseThrow();
        assertThat(after.getMajorId()).isEqualTo(majorRepository.findByMajorNo("0102").orElseThrow().getId());
        assertThat(after.getCollegeId()).isEqualTo(collegeRepository.findByCollegeNo("01").orElseThrow().getId());
        // 关联落库时专业文本同步为主数据名称
        assertThat(after.getMajor()).isEqualTo("软件工程");
    }

    @Test
    void backfill_matchesSeedMajorText_andReportsFailures() {
        // 模拟存量数据:一条专业文本可精确匹配主数据,一条不可匹配
        jdbcTemplate.update("INSERT INTO student (student_no, name, gender, class_name, major, grade_year, status, enroll_date) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                "S0101032099908", "回填甲", "男", "网工2401", "网络工程", 2024, "在读", "2024-09-01");
        jdbcTemplate.update("INSERT INTO student (student_no, name, gender, class_name, major, grade_year, status, enroll_date) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                "S0101032099909", "回填乙", "男", "网工2401", "不存在的专业", 2024, "在读", "2024-09-01");

        MajorBackfillService.BackfillReport report = backfillService.backfillExisting();

        assertThat(report.totalCandidates()).isEqualTo(2);
        assertThat(report.matched()).isEqualTo(1);
        assertThat(report.failures()).hasSize(1);
        assertThat(report.failures().get(0).studentNo()).isEqualTo("S0101032099909");
        assertThat(report.failures().get(0).majorText()).isEqualTo("不存在的专业");

        Major major = majorRepository.findByMajorNo("0103").orElseThrow();
        Student matched = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099908")).findFirst().orElseThrow();
        assertThat(matched.getMajorId()).isEqualTo(major.getId());
        assertThat(matched.getCollegeId()).isEqualTo(major.getCollegeId());
        Student failed = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099909")).findFirst().orElseThrow();
        assertThat(failed.getMajorId()).isNull();
        assertThat(failed.getCollegeId()).isNull();

        // 回填有审计
        Integer audited = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM audit_log WHERE action = 'STUDENT_MAJOR_BACKFILL' "
                        + "AND detail LIKE '%候选 2 条,回填 1 条,失败保留 NULL 1 条%'",
                Integer.class);
        assertThat(audited).isGreaterThanOrEqualTo(1);
    }

    @Test
    void teacherCollegeColumn_nullableAndAssignable() {
        Teacher teacher = new Teacher();
        teacher.setTeacherNo(FIXED_TEACHER_NO);
        teacher.setName("关联教师");
        teacher.setGender("男");
        teacher.setDepartment("计算机学院");
        teacher = teacherRepository.save(teacher);
        // 可空渐进:未指定学院可保存(B-12 归属 API 落地后强制)
        assertThat(teacherRepository.findById(teacher.getId()).orElseThrow().getCollegeId()).isNull();
        College college = collegeRepository.findByCollegeNo("01").orElseThrow();
        teacher.setCollegeId(college.getId());
        teacherRepository.save(teacher);
        assertThat(teacherRepository.findById(teacher.getId()).orElseThrow().getCollegeId())
                .isEqualTo(college.getId());
    }

    @Test
    void studentApi_listStudents_byClassMajorGrade() throws Exception {
        String noJia = createStudentViaApi("名册甲", "网工2401", "网络工程", "01", "0103");
        String noYi = createStudentViaApi("名册乙", "网工2401", "网络工程", "01", "0103");
        String noBing = createStudentViaApi("名册丙", "经济2401", "经济学", "02", "0201");

        // 按班级:在读两名,按学号升序(自动生成流水递增,创建序即升序)
        var byClass = studentApi.listStudents("网工2401", null, null);
        assertThat(byClass).extracting("studentNo")
                .containsExactly(noJia, noYi);
        // 按专业号:仅落了关联的学生(共享库含 B-11 种子,0103 专业下规模较大,断言包含测试数据即可)
        var byMajor = studentApi.listStudents(null, "0103", null);
        assertThat(byClass.size()).isEqualTo(2);
        assertThat(byMajor).extracting("studentNo").contains(noJia);
        var enrolled = byMajor.stream().filter(s -> s.studentNo().equals(noJia)).findFirst().orElseThrow();
        assertThat(enrolled.id()).isEqualTo(byClass.get(0).id());
        // 按年级(共享库 2024 级含种子数据,断言包含测试造的 3 名学生)
        var byGrade = studentApi.listStudents(null, null, 2024);
        assertThat(byGrade).extracting("studentNo")
                .contains(noJia, noYi, noBing);
        // 全空条件拒绝
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
                () -> studentApi.listStudents(null, null, null));
        // 专业号不存在
        org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
                () -> studentApi.listStudents(null, "9999", null));
        // 休学后不再出现在在校名册(仅在读/延毕)
        Student second = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(noYi)).findFirst().orElseThrow();
        mockMvc.perform(patch("/api/students/" + second.getId() + "/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"status\":\"休学\",\"reason\":\"名册测试\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(studentApi.listStudents("网工2401", null, null)).hasSize(1);
    }

    @Test
    void statusChange_yanbiTransitions_allowed() throws Exception {
        String no = createStudentViaApi("延毕甲", "网工2401", "网络工程", "01", "0103");
        long id = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no)).findFirst().orElseThrow().getId();
        // 在读→延毕
        mockMvc.perform(patch("/api/students/" + id + "/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"status\":\"延毕\",\"reason\":\"学分未修满\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(studentRepository.findById(id).orElseThrow().getStatus()).isEqualTo("延毕");
        // 延毕→毕业
        mockMvc.perform(patch("/api/students/" + id + "/status").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).with(csrf().asHeader())
                        .content("{\"status\":\"毕业\",\"reason\":\"延毕后毕业\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertThat(studentRepository.findById(id).orElseThrow().getStatus()).isEqualTo("毕业");
    }

    // ---------- 辅助 ----------

    /** API 造数:不传学号由后端自动生成,回读生成学号供断言与清理 */
    private String createStudentViaApi(String name, String className,
                                       String major, String collegeNo, String majorNo) throws Exception {
        String body = "{\"studentNo\":\"\",\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                + "\"className\":\"" + className + "\",\"major\":\"" + major + "\",\"gradeYear\":2024,"
                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\""
                + (collegeNo != null ? ",\"collegeNo\":\"" + collegeNo + "\",\"majorNo\":\"" + majorNo + "\"" : "")
                + "}";
        MvcResult result = mockMvc.perform(post("/api/students").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        String generatedNo = studentRepository.findById(id).orElseThrow().getStudentNo();
        createdStudentNos.add(generatedNo);
        return generatedNo;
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
