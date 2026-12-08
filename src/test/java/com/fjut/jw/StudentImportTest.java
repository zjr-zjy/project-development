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
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentImportTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<String> createdStudentNos = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        createdStudentNos.clear();
        createdUsernames.clear();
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
                        org.hamcrest.Matchers.containsString("student-import-template.xlsx")))
                .andReturn();
        try (XSSFWorkbook workbook = new XSSFWorkbook(
                new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            Row header = workbook.getSheetAt(0).getRow(0);
            assertThat(header.getCell(0).getStringCellValue()).isEqualTo("学号");
            assertThat(header.getCell(8).getStringCellValue()).isEqualTo("入学日期");
        }
    }

    @Test
    void importCsv_allValid_writesAllAndLinksAccounts() throws Exception {
        String csv = """
                学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期
                2024070101,导入甲,男,网工2401,网络工程,2024,13844005111,a@school.edu,2024-09-01
                2024070102,导入乙,女,网工2401,网络工程,2024,,b@school.edu,2024-09-01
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
        createdStudentNos.add("2024070101");
        createdStudentNos.add("2024070102");

        // 批量写入 + 账户联动
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("2024070101")).count()).isEqualTo(1);
        UserAccount account = accountRepository.findByUsername("2024070101").orElseThrow();
        assertThat(account.getRole()).isEqualTo(Role.STUDENT);
        createdUsernames.add("2024070101");
        createdUsernames.add("2024070102");
    }

    @Test
    void importCsv_withErrors_writesNothing() throws Exception {
        String csv = """
                学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期
                2024070201,导入丙,男,网工2401,网络工程,2024,,,2024-09-01
                ,无学号,男,网工2401,网络工程,2024,,,2024-09-01
                2024070201,文件内重复,男,网工2401,网络工程,2024,,,2024-09-01
                2024070203,性别非法,未知,网工2401,网络工程,2024,,,2024-09-01
                2024070204,日期非法,男,网工2401,网络工程,2024,,,2024/09/01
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
        createStudent("2024070301", "库内已有");
        String csv = """
                学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期
                2024070301,库内重复导入,男,网工2401,网络工程,2024,,,2024-09-01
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
            String[] headers = {"学号", "姓名", "性别", "班级", "专业", "入学年份", "手机号", "邮箱", "入学日期"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row data = workbook.getSheetAt(0).createRow(1);
            String[] cells = {"2024070501", "导入丁", "男", "网工2401", "网络工程", "2024",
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
        createdStudentNos.add("2024070501");
        createdUsernames.add("2024070501");
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("2024070501")).count()).isEqualTo(1);
    }

    @Test
    void importCsv_missingColumns_returns2006Not500() throws Exception {
        // KeLong 审查 S1:数据行少于 9 列应返回行级"列数"错误,而不是 ArrayIndexOutOfBoundsException 500
        String csv = """
                学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期
                2024070701,缺列行,男,网工2401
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
                .andExpect(jsonPath("$.data.errors[0].message").value("数据行列数不足,应为 9 列,实际 4 列"));
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("2024070701")).count()).isZero();
    }

    @Test
    void importCsv_quotedCommaAndNewline_parsedByRfc4180() throws Exception {
        // KeLong 审查 L3:引号内逗号与换行不分割(RFC 4180),含多行内容的合法 CSV 正常导入
        String csv = "学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期\n"
                + "2024070801,\"多行,姓名\",男,网工2401,\"网络工程,\n信息安全方向\",2024,,,2024-09-01\n";
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "quoted.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.successCount").value(1))
                .andExpect(jsonPath("$.data.failureCount").value(0));
        createdStudentNos.add("2024070801");
        createdUsernames.add("2024070801");
        Student student = studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("2024070801")).findFirst().orElseThrow();
        // 引号内逗号与换行完整保留
        assertThat(student.getName()).isEqualTo("多行,姓名");
        assertThat(student.getMajor()).isEqualTo("网络工程,\n信息安全方向");
    }

    @Test
    void importCsv_accountConflict_returns1008WithStudentNo() throws Exception {
        // KeLong 审查 L2:校验通过但账户用户名冲突时,整批回滚且 message 带学号定位
        createAccount("2024070901", Role.STUDENT);
        String csv = """
                学号,姓名,性别,班级,专业,入学年份,手机号,邮箱,入学日期
                2024070901,账户冲突,男,网工2401,网络工程,2024,,,2024-09-01
                """;
        mockMvc.perform(multipart("/api/students/import")
                        .file(new MockMultipartFile("file", "conflict.csv",
                                "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                        .session(adminSession)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(1008))
                .andExpect(jsonPath("$.message",
                        org.hamcrest.Matchers.containsString("学号 2024070901")));
        // 整批未写入:学生记录不存在
        assertThat(studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals("2024070901") && s.getName().equals("账户冲突"))
                .count()).isZero();
        createdStudentNos.add("2024070901");
    }

    private void createStudent(String studentNo, String name) throws Exception {
        String body = "{\"studentNo\":\"" + studentNo + "\",\"name\":\"" + name + "\",\"gender\":\"男\","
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
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        account.setRole(role);
        account.setStatus(1);
        accountRepository.save(account);
        createdUsernames.add(username);
    }

    private MockHttpSession login(String username) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Passw0rd\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }
}
