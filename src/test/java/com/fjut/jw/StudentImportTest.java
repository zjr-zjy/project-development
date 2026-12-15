package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-04 学生批量导入自测:模板下载、CSV/XLSX 全成功、错误不写入(行级清单)、
 * 文件内重复与库内重复、错误表头 2005、账户批量联动。
 * B-10 模板扩展:11 列(新增学院号/专业号)、学号 14 位口径(S+学院号2+专业号4+年份4+流水3)、编号校验与强制关联落库。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentImportTest {

    @Autowired
    private MockMvc mockMvc;

    /** 01 计算机学院(B-10 导入编号关联造数用,CollegeDto.id 为字符串契约) */
    @Autowired
    private com.fjut.jw.student.CollegeApi collegeApi;

    private String csCollegeId;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    /** 本测试固定学号(14 位新格式),BeforeEach 防御性清理共享库可能残留的行;
     *  末尾 10 位以下条目为历史遗留清理兜底,保留避免旧库残留 */
    private static final String[] FIXED_STUDENT_NOS = {
            "S0101032099001", "S0101032099002",
            "S0101032099101", "S0101032099102",
            "S0101032099201",
            "S0101032099301",
            "S0101032099401",
            "S0101032099501",
            "S0101032099601", "S0101032099602", "S0101032099603", "S0101032099604", "S0102012099605", "S0101032099606",
            "2024070101", "2024070102", "2024070201", "2024070301", "2024070501", "2024070701", "2024070801", "2024070901"
    };

    @BeforeEach
    void setUp() throws Exception {
        if (csCollegeId == null) {
            csCollegeId = collegeApi.listAll().stream()
                    .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        }
        createdStudentNos.clear();
        createdUsernames.clear();
        for (String studentNo : FIXED_STUDENT_NOS) {
            studentRepository.findAll().stream()
                    .filter(s -> s.getStudentNo().equals(studentNo))
                    .forEach(s -> {
                        accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                                .ifPresent(accountRepository::delete);
                        studentRepository.delete(s);
                    });
        }
        createAccount("admin_b04", Role.ADMIN);
        adminSession = login("admin_b04");
    }

    @AfterEach
    void cleanup() {
        createdStudentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(s -> {
                    accountRepository.findByRoleAndRefId(Role.STUDENT, s.getId())
                            .ifPresent(accountRepository::delete);
                    studentRepository.delete(s);
                }));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_b04").ifPresent(accountRepository::delete);
    }

    @Test
    void downloadTemplate_returnsXlsxWithHeaders() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/students/import-template").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("filename*=UTF-8''")))
                .andReturn();
        // 下载文件名中文化(界面英文清理):RFC 5987 编码,解码后断言中文文件名
        String disposition = result.getResponse().getHeader("Content-Disposition");
        String encodedName = disposition.substring(disposition.indexOf("filename*=UTF-8''")
                + "filename*=UTF-8''".length());
        assertThat(java.net.URLDecoder.decode(encodedName, java.nio.charset.StandardCharsets.UTF_8))
                .isEqualTo("学生导入模板.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            Row header = workbook.getSheetAt(0).getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("学号");
            // B-10:第 6/7 列为学院号/专业号,共 11 列
            assertThat(header.getCell(5).getStringCellValue()).isEqualTo("学院号");
            assertThat(header.getCell(6).getStringCellValue()).isEqualTo("专业号");
            assertThat(header.getCell(10).getStringCellValue()).isEqualTo("入学日期");
        }
    }

    @Test
    void importCsv_allValid_writesAllAndLinksAccounts() throws Exception {
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099001,导入甲,男,网工2401,网络工程,01,0103,2024,13844005111,a@school.edu,2024-09-01
                S0101032099002,导入乙,女,网工2401,网络工程,01,0103,2024,,b@school.edu,2024-09-01
                """;
        MvcResult result = mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "students.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.successCount").value(2))
                .andExpect(jsonPath("$.data.failureCount").value(0))
                .andReturn();
        createdStudentNos.add("S0101032099001");
        createdStudentNos.add("S0101032099002");

        // 批量写入 + 账户联动 + 强制关联落库(B-10)
        Student first = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099001")).findFirst().orElseThrow();
        assertThat(first.getMajorId()).isNotNull();
        assertThat(first.getCollegeId()).isNotNull();
        UserAccount account = accountRepository.findByUsername("S0101032099001").orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.STUDENT);
        createdUsernames.add("S0101032099001");
        createdUsernames.add("S0101032099002");
    }

    @Test
    void importCsv_withErrors_writesNothing() throws Exception {
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099101,导入丙,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                ,无学号,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                S0101032099101,文件内重复,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                S0101032099102,性别非法,未知,网工2401,网络工程,01,0103,2024,,,2024-09-01
                S0101032099103,日期非法,男,网工2401,网络工程,01,0103,2024,,,2024/09/01
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "bad.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2006))
                .andExpect(jsonPath("$.data.successCount").value(0))
                .andExpect(jsonPath("$.data.failureCount").value(4))
                .andExpect(jsonPath("$.data.errors.length()").value(4))
                .andExpect(jsonPath("$.data.errors[0].row").value(3))
                .andExpect(jsonPath("$.data.errors[0].column").value("学号"))
                .andExpect(jsonPath("$.data.errors[1].row").value(4))
                .andExpect(jsonPath("$.data.errors[1].column").value("学号"))
                .andExpect(jsonPath("$.data.errors[2].row").value(5))
                .andExpect(jsonPath("$.data.errors[2].column").value("性别"))
                .andExpect(jsonPath("$.data.errors[3].row").value(6))
                .andExpect(jsonPath("$.data.errors[3].column").value("入学日期"))
                .andReturn();
        // 验收要点:错误文件不写入任何数据
        assertThat(studentRepository.findAll().stream()
                .filter(s -> createdStudentNos.contains(s.getStudentNo())).count()).isZero();
    }

    @Test
    void importCsv_existingStudentNo_rejectedAs2006() throws Exception {
        createStudent("S0101032099201", "库内已有");
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099201,库内重复导入,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "dup.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2006))
                .andExpect(jsonPath("$.data.errors[0].column").value("学号"))
                .andExpect(jsonPath("$.data.errors[0].message").value("学号已存在"));
        createdStudentNos.add("S0101032099201");
        createdUsernames.add("S0101032099201");
    }

    @Test
    void importCsv_badHeader_returns2005() throws Exception {
        String csv = "学号,姓名,性别,班级\n2024070401,张三,男,网工2401";
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "bad-header.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2005));
    }

    @Test
    void importXlsx_allValid_writesAll() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Row header = workbook.createSheet("学生导入模板").createRow(0);
            String[] headers = {"学号", "姓名", "性别", "班级", "专业", "学院号", "专业号",
                    "入学年份", "手机号", "邮箱", "入学日期"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row data = workbook.getSheetAt(0).createRow(1);
            String[] cells = {"S0101032099301", "导入丁", "男", "网工2401", "网络工程", "01", "0103", "2024",
                    "13855006111", "d@school.edu", "2024-09-01"};
            for (int i = 0; i < cells.length; i++) {
                data.createCell(i).setCellValue(cells[i]);
            }
            workbook.write(out);
            xlsx = out.toByteArray();
        }
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "students.xlsx",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.successCount").value(1));
        createdStudentNos.add("S0101032099301");
        createdUsernames.add("S0101032099301");
        Student student = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099301")).findFirst().orElseThrow();
        assertThat(student.getMajorId()).isNotNull();
        assertThat(student.getCollegeId()).isNotNull();
    }

    @Test
    void importCsv_missingColumns_returns2006Not500() throws Exception {
        // KeLong 审查 S1:数据行少于 11 列应返回行级"列数"错误,而不是 ArrayIndexOutOfBoundsException 500
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099402,缺列行,男,网工2401
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "short.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2006))
                .andExpect(jsonPath("$.data.successCount").value(0))
                .andExpect(jsonPath("$.data.errors[0].row").value(2))
                .andExpect(jsonPath("$.data.errors[0].column").value("列数"))
                .andExpect(jsonPath("$.data.errors[0].message").value("数据行列数不足,应为 11 列,实际 4 列"));
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099402")).count()).isZero();
    }

    @Test
    void importCsv_quotedCommaAndNewline_parsedByRfc4180() throws Exception {
        // KeLong 审查 L3:引号内逗号与换行不分割(RFC 4180),含多行内容的合法 CSV 正常导入
        String csv = "学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期\n"
                + "S0101032099401,\"多行,姓名\",男,\"网工\n2401,甲班\",网络工程,01,0103,2024,,,2024-09-01\n";
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "quoted.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.successCount").value(1))
                .andExpect(jsonPath("$.data.failureCount").value(0));
        createdStudentNos.add("S0101032099401");
        createdUsernames.add("S0101032099401");
        Student student = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099401")).findFirst().orElseThrow();
        // 引号内逗号与换行完整保留
        assertThat(student.getName()).isEqualTo("多行,姓名");
        assertThat(student.getClassName()).isEqualTo("网工\n2401,甲班");
        assertThat(student.getMajor()).isEqualTo("网络工程");
    }

    @Test
    void importCsv_collegeMajorNoErrors_rowLocated() throws Exception {
        // B-10:学院号/专业号按编号校验,错误在行级清单中定位到对应列
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099601,学院不存在,男,网工2401,网络工程,99,0103,2024,,,2024-09-01
                S0101032099602,专业不存在,男,网工2401,网络工程,01,9999,2024,,,2024-09-01
                S0101032099603,编号不匹配,男,网工2401,网络工程,02,0103,2024,,,2024-09-01
                S0101032099604,专业不一致,男,网工2401,经济学,01,0103,2024,,,2024-09-01
                S0102012099605,学号不一致,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                S0101032099606,编号缺失,男,网工2401,网络工程,,0103,2024,,,2024-09-01
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "nos.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(2006))
                .andExpect(jsonPath("$.data.successCount").value(0))
                .andExpect(jsonPath("$.data.failureCount").value(6))
                .andExpect(jsonPath("$.data.errors[0].row").value(2))
                .andExpect(jsonPath("$.data.errors[0].column").value("学院号"))
                .andExpect(jsonPath("$.data.errors[0].message").value("学院号不存在"))
                .andExpect(jsonPath("$.data.errors[1].row").value(3))
                .andExpect(jsonPath("$.data.errors[1].column").value("专业号"))
                .andExpect(jsonPath("$.data.errors[1].message").value("专业号不存在"))
                .andExpect(jsonPath("$.data.errors[2].row").value(4))
                .andExpect(jsonPath("$.data.errors[2].column").value("专业号"))
                .andExpect(jsonPath("$.data.errors[2].message").value("学院号与专业号不匹配"))
                .andExpect(jsonPath("$.data.errors[3].row").value(5))
                .andExpect(jsonPath("$.data.errors[3].column").value("专业"))
                .andExpect(jsonPath("$.data.errors[3].message").value("专业与专业号不一致,应为[网络工程]"))
                .andExpect(jsonPath("$.data.errors[4].row").value(6))
                .andExpect(jsonPath("$.data.errors[4].column").value("学号"))
                .andExpect(jsonPath("$.data.errors[4].message").value("学号第4~7位应与专业号一致"))
                .andExpect(jsonPath("$.data.errors[5].row").value(7))
                .andExpect(jsonPath("$.data.errors[5].column").value("学院号"))
                .andExpect(jsonPath("$.data.errors[5].message").value("学院号不能为空"));
        // 错误文件不写入任何数据
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().startsWith("S01010320996") || s.getStudentNo().equals("S0102012099605"))
                .count()).isZero();
    }

    @Test
    void importCsv_accountConflict_returns1008WithStudentNo() throws Exception {
        // KeLong 审查 L2:校验通过但账户用户名冲突时,整批回滚且 message 带学号定位
        createAccount("S0101032099501", Role.STUDENT);
        String csv = """
                学号,姓名,性别,班级,专业,学院号,专业号,入学年份,手机号,邮箱,入学日期
                S0101032099501,账户冲突,男,网工2401,网络工程,01,0103,2024,,,2024-09-01
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "conflict.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1008))
                .andExpect(jsonPath("$.message",
                        org.hamcrest.Matchers.containsString("学号 S0101032099501")));
        // 整批未写入:学生记录不存在
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("S0101032099501") && s.getName().equals("账户冲突"))
                .count()).isZero();
        createdStudentNos.add("S0101032099501");
    }

    private void createStudent(String studentNo, String name) throws Exception {
        String body = "{\"studentNo\":\"" + studentNo + "\",\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId + "\","
                + "\"className\":\"网工2401\",\"major\":\"网络工程\",\"gradeYear\":2024,"
                + "\"phone\":\"\",\"email\":\"\",\"enrollDate\":\"2024-09-01\"}";
        mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        createdStudentNos.add(studentNo);
        createdUsernames.add(studentNo);
    }

    private void createAccount(String username, Role role) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("12345678a"));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        createdUsernames.add(username);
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
