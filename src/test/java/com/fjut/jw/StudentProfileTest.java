package com.fjut.jw;

import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentStatusDto;
import com.fjut.jw.student.internal.model.Student;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * B-08 个人档案查询自测:学生/教师本人只读档案(完整联系方式)、
 * 角色越权 403、未登录 401、StudentApi 实现(getStatus/getBasic/exists)供角色 D/E 联调。
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private StudentApi studentApi;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<Long> createdTeacherIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession studentSession;
    private MockHttpSession teacherSession;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        createdStudentIds.clear();
        createdTeacherIds.clear();
        createdUsernames.clear();
        createAccount("admin_b08", Role.ADMIN, null);
        adminSession = login("admin_b08", "Passw0rd");
    }

    @AfterEach
    void cleanup() {
        createdStudentIds.forEach(id -> studentRepository.findById(id).ifPresent(s -> {
            accountRepository.findByRoleAndRefId(Role.STUDENT, id).ifPresent(accountRepository::delete);
            studentRepository.delete(s);
        }));
        createdTeacherIds.forEach(id -> teacherRepository.findById(id).ifPresent(t -> {
            accountRepository.findByRoleAndRefId(Role.TEACHER, id).ifPresent(accountRepository::delete);
            teacherRepository.delete(t);
        }));
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    @Test
    void student_seesOwnProfile_withFullContact() throws Exception {
        Student student = createStudentWithAccount("档案甲", "13999008111", "jia@school.edu");
        String generatedNo = student.getStudentNo();
        studentSession = login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
        mockMvc.perform(get("/api/students/me").session(studentSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.studentNo").value(generatedNo))
                .andExpect(jsonPath("$.data.name").value("档案甲"))
                .andExpect(jsonPath("$.data.status").value("在读"))
                // 本人可见完整手机号(非脱敏)
                .andExpect(jsonPath("$.data.phone").value("13999008111"))
                .andExpect(jsonPath("$.data.email").value("jia@school.edu"))
                .andExpect(jsonPath("$.data.id").isString());
    }

    @Test
    void teacher_seesOwnProfile() throws Exception {
        Teacher teacher = createTeacherWithAccount("TB08001", "档案师", "13799009111");
        teacherSession = login("TB08001", "Passw0rd");
        mockMvc.perform(get("/api/teachers/me").session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.teacherNo").value("TB08001"))
                .andExpect(jsonPath("$.data.name").value("档案师"))
                .andExpect(jsonPath("$.data.department").value("网络工程系"))
                .andExpect(jsonPath("$.data.phone").value("13799009111"));
    }

    @Test
    void adminRole_forbiddenOnStudentMe() throws Exception {
        mockMvc.perform(get("/api/students/me").session(adminSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void studentRole_forbiddenOnTeacherMe() throws Exception {
        Student student = createStudentWithAccount("档案乙", "", "");
        String generatedNo = student.getStudentNo();
        studentSession = login(generatedNo, generatedNo.substring(generatedNo.length() - 6));
        mockMvc.perform(get("/api/teachers/me").session(studentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));
    }

    @Test
    void anonymous_returns401() throws Exception {
        mockMvc.perform(get("/api/students/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(1004));
    }

    @Test
    void studentApi_exposesStatusBasicExists() throws Exception {
        Student student = createStudentWithAccount("档案丙", "", "");
        StudentStatusDto status = studentApi.getStatus(student.getId());
        assertThat(status.exists()).isTrue();
        assertThat(status.status()).isEqualTo("在读");
        assertThat(studentApi.exists(student.getId())).isTrue();
        assertThat(studentApi.getBasic(student.getId()).studentNo()).isEqualTo(student.getStudentNo());
        // 不存在:exists=false 不抛异常
        StudentStatusDto missing = studentApi.getStatus(999999999L);
        assertThat(missing.exists()).isFalse();
        assertThat(missing.status()).isNull();
        assertThat(studentApi.exists(999999999L)).isFalse();
    }

    /** 学生造数走真实 API:不传学号由后端自动生成(S+学院号+专业号+入学年份+流水)并联动建账户,回读生成学号 */
    private Student createStudentWithAccount(String name, String phone, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/students")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"studentNo\":\"\",\"name\":\"" + name
                                + "\",\"gender\":\"男\",\"className\":\"网工2401\",\"major\":\"网络工程\""
                                + ",\"gradeYear\":2024,\"phone\":\"" + phone + "\",\"email\":\"" + email + "\""
                                + ",\"enrollDate\":\"2024-09-01\",\"collegeNo\":\"01\",\"majorNo\":\"0103\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdStudentIds.add(id);
        return studentRepository.findById(id).orElseThrow();
    }

    private Teacher createTeacherWithAccount(String teacherNo, String name, String phone) {
        Teacher teacher = new Teacher();
        teacher.setTeacherNo(teacherNo);
        teacher.setName(name);
        teacher.setGender("女");
        teacher.setDepartment("网络工程系");
        teacher.setPhone(phone.isBlank() ? null : phone);
        teacher = teacherRepository.save(teacher);
        createdTeacherIds.add(teacher.getId());
        createAccount(teacherNo, Role.TEACHER, teacher.getId());
        return teacher;
    }

    private void createAccount(String username, Role role, Long refId) {
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        account.setRole(role);
        account.setStatus(1);
        account.setRefId(refId);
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
