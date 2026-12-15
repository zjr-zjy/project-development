package com.fjut.jw;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.Attachment;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.shared.attachment.AttachmentStore;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * D-12 附件与点名册自测:
 * 附件仅 M 类申请支持(非 M 类 7006),上传仅申请人本人(他人 7007),大小与类型校验 7006
 * (AttachmentStore:10MB/pdf-jpg-png-docx);列表与下载对本人与 ADMIN 审核角色开放;
 * 点名册 GET /api/teaching-classes/{courseId}/roster:教师限本人任教课程(越权 403)、
 * 管理员任意、学生禁查,名单仅学号/姓名/班级(EnrollmentApi 名单来源,mock 隔离)。
 * 附件经 AttachmentStore 落盘(deploy/uploads),tearDown 清理测试文件。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AttachmentRosterTest {

    private static final String TEACHER_NO = "T01192";
    private static final String OTHER_TEACHER_NO = "T01193";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private AttachmentStore attachmentStore;

    @Autowired
    private UserAccountRepository accountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private CollegeApi collegeApi;

    @Autowired
    private MajorApi majorApi;

    /** 01 学院首个专业(工号自动生成归属与清理前缀,MajorDto.id 为字符串契约) */
    private MajorDto csMajor;

    @Autowired
    private TeacherRepository teacherRepository;

    @MockBean
    private EnrollmentApi enrollmentApi;

    private MockHttpSession teacherSession;
    private MockHttpSession otherSession;
    private MockHttpSession adminSession;
    private MockHttpSession studentSession;

    private long teacherId;
    private long otherTeacherId;
    private long ownCourseId;
    private long otherCourseId;

    private final List<String> usernames = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        usernames.clear();
        cleanupTeachers();
        cleanupCourses();

        createAccount("admin_d12", Role.ADMIN);
        createAccount("student_d12", Role.STUDENT, 999999L);
        adminSession = login("admin_d12", "Passw0rd");
        studentSession = login("student_d12", "Passw0rd");

        teacherId = createTeacher(TEACHER_NO, "D12附件教师");
        otherTeacherId = createTeacher(OTHER_TEACHER_NO, "D12他人教师");
        String teacherNo = teacherNoOf(teacherId);
        String otherTeacherNo = teacherNoOf(otherTeacherId);
        // 关联账户初始密码为工号后 6 位
        teacherSession = login(teacherNo, teacherNo.substring(Math.max(0, teacherNo.length() - 6)));
        otherSession = login(otherTeacherNo, otherTeacherNo.substring(Math.max(0, otherTeacherNo.length() - 6)));

        ownCourseId = createCourse("GE9305", teacherId);
        otherCourseId = createCourse("GE9306", otherTeacherId);
    }

    @AfterEach
    void tearDown() {
        // 清理附件磁盘文件(经 AttachmentStore 白名单解析)
        for (Attachment attachment : attachmentRepository.findAll()) {
            try {
                Files.deleteIfExists(attachmentStore.resolve(attachment.getStoragePath()));
            } catch (Exception ignored) {
                // 清理失败不影响断言,残留文件由月目录生命周期管理
            }
        }
        attachmentRepository.deleteAll();
        applicationRepository.deleteAll();
        cleanupTeachers();
        cleanupCourses();
        usernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
    }

    /** 清理测试课程(GE9305/GE9306@2026-2027-1,先级联删排课行再删课程,幂等防唯一键残留) */
    private void cleanupCourses() {
        jdbcTemplate.update("DELETE FROM course_schedule WHERE course_id IN "
                + "(SELECT id FROM course WHERE course_no IN ('GE9305','GE9306') AND semester = '2026-2027-1')");
        jdbcTemplate.update("DELETE FROM course WHERE course_no IN ('GE9305','GE9306') AND semester = '2026-2027-1'");
    }

    /** 按自动工号前缀(T+01+专业号+2026)清理教师与联动账户,防重跑残留 */
    private void cleanupTeachers() {
        String prefix = "T01" + csMajor().majorNo() + "2026";
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(prefix))
                .forEach(teacherRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(prefix))
                .forEach(accountRepository::delete);
    }

    @Test
    void uploadListAndDownloadByApplicant() throws Exception {
        String appId = submitM();
        byte[] content = "证明材料内容".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        MvcResult uploaded = upload(appId, "证明材料.pdf", content, teacherSession)
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.fileName").value("证明材料.pdf"))
                .andReturn();
        long fileId = extractFileId(uploaded);

        // 列表:本人可见
        mockMvc.perform(get("/api/applications/{appId}/attachments", appId).session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].fileName").value("证明材料.pdf"));

        // 下载:本人可取回同一内容,Content-Disposition 带原始文件名
        MvcResult downloaded = mockMvc.perform(get("/api/applications/attachments/{fileId}", fileId)
                        .session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("filename*=UTF-8''")))
                .andReturn();
        assertThat(downloaded.getResponse().getContentAsByteArray()).isEqualTo(content);
    }

    @Test
    void uploadRejectsNonMApplication() throws Exception {
        String appId = submitX();
        upload(appId, "材料.pdf", "x".getBytes(), teacherSession)
                .andExpect(jsonPath("$.code").value(7006));
    }

    @Test
    void uploadRejectsDisallowedType() throws Exception {
        String appId = submitM();
        upload(appId, "脚本.txt", "x".getBytes(), teacherSession)
                .andExpect(jsonPath("$.code").value(7006));
    }

    @Test
    void uploadRejectsOversize() throws Exception {
        String appId = submitM();
        byte[] oversize = new byte[(int) (10L * 1024 * 1024 + 1)];
        upload(appId, "超大.pdf", oversize, teacherSession)
                .andExpect(jsonPath("$.code").value(7006));
    }

    @Test
    void uploadDeniedForOtherApplicant() throws Exception {
        String appId = submitM();
        upload(appId, "越权.pdf", "x".getBytes(), otherSession)
                .andExpect(jsonPath("$.code").value(7007));
        assertThat(attachmentRepository.count()).isZero();
    }

    @Test
    void listAndDownloadDeniedForOtherTeacher() throws Exception {
        String appId = submitM();
        MvcResult uploaded = upload(appId, "材料.png", "x".getBytes(), teacherSession)
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long fileId = extractFileId(uploaded);

        mockMvc.perform(get("/api/applications/{appId}/attachments", appId).session(otherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(7007));
        mockMvc.perform(get("/api/applications/attachments/{fileId}", fileId).session(otherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(7007));
    }

    @Test
    void adminCanListAndDownload() throws Exception {
        String appId = submitM();
        byte[] content = "审核可见内容".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        MvcResult uploaded = upload(appId, "材料.docx", content, teacherSession)
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long fileId = extractFileId(uploaded);

        mockMvc.perform(get("/api/applications/{appId}/attachments", appId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.length()").value(1));

        MvcResult downloaded = mockMvc.perform(get("/api/applications/attachments/{fileId}", fileId)
                        .session(adminSession))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(downloaded.getResponse().getContentAsByteArray()).isEqualTo(content);
    }

    @Test
    void rosterReturnsTeachingClassAndStudents() throws Exception {
        when(enrollmentApi.listActiveStudents(eq(ownCourseId))).thenReturn(List.of(
                new EnrollmentStudentDto(1L, 101L, "99250101", "张三", "网工2401"),
                new EnrollmentStudentDto(2L, 102L, "99250102", "李四", "网工2401")));

        mockMvc.perform(get("/api/teaching-classes/{courseId}/roster", ownCourseId).session(teacherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.courseNo").value("GE9305"))
                .andExpect(jsonPath("$.data.semester").value("2026-2027-1"))
                .andExpect(jsonPath("$.data.teacherName").value("D12附件教师"))
                .andExpect(jsonPath("$.data.students.length()").value(2))
                .andExpect(jsonPath("$.data.students[0].studentNo").value("99250101"))
                .andExpect(jsonPath("$.data.students[0].className").value("网工2401"));
    }

    @Test
    void rosterAccessGuards() throws Exception {
        when(enrollmentApi.listActiveStudents(eq(otherCourseId))).thenReturn(List.of());

        // 他人任教课程:HTTP 403(FORBIDDEN,同一期 roster 口径)
        mockMvc.perform(get("/api/teaching-classes/{courseId}/roster", otherCourseId).session(teacherSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 学生禁查:HTTP 403
        mockMvc.perform(get("/api/teaching-classes/{courseId}/roster", ownCourseId).session(studentSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(1005));

        // 管理员任意课程
        mockMvc.perform(get("/api/teaching-classes/{courseId}/roster", otherCourseId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.students.length()").value(0));
    }

    /** 教师提交 M 类申请并返回申请号 */
    private String submitM() throws Exception {
        return submit("M", "{\"fields\":[{\"field\":\"phone\",\"newValue\":\"13800000001\"}],"
                + "\"reason\":\"手机号变更申请\"}");
    }

    /** 教师提交 X 类申请并返回申请号 */
    private String submitX() throws Exception {
        return submit("X", "{\"courseName\":\"附件测试课程\",\"natureCode\":\"必修\",\"hours\":32,"
                + "\"credits\":2,\"capacity\":50,\"majors\":[\"0101\"],\"semester\":\"2026-1\"}");
    }

    private String submit(String type, String payloadJson) throws Exception {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("type", type);
        body.set("payload", objectMapper.readTree(payloadJson));
        MvcResult result = mockMvc.perform(post("/api/applications")
                        .session(teacherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.appId");
    }

    private org.springframework.test.web.servlet.ResultActions upload(String appId, String fileName, byte[] content, MockHttpSession session) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", fileName,
                MediaType.APPLICATION_OCTET_STREAM_VALUE, content);
        return mockMvc.perform(multipart("/api/applications/{appId}/attachments", appId)
                        .file(file)
                        .session(session)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk());
    }

    private long extractFileId(MvcResult uploaded) throws Exception {
        Number fileId = com.jayway.jsonpath.JsonPath.read(
                uploaded.getResponse().getContentAsString(), "$.data.fileId");
        return fileId.longValue();
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
        String csCollegeId = collegeApi.listAll().stream()
                .filter(c -> "01".equals(c.collegeNo())).findFirst().orElseThrow().id();
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":\"" + csCollegeId
                                + "\",\"majorId\":\"" + csMajor().id() + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于登录与清理
        usernames.add(teacherNoOf(id));
        return id;
    }

    /** 回读自动生成的工号(登录用) */
    private String teacherNoOf(long teacherId) {
        return teacherRepository.findById(teacherId).orElseThrow().getTeacherNo();
    }

    /** 01 学院首个专业懒加载缓存(工号自动生成归属与清理前缀) */
    private MajorDto csMajor() {
        if (csMajor == null) {
            csMajor = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow();
        }
        return csMajor;
    }

    private long createCourse(String courseNo, long teacherId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseNo\":\"" + courseNo + "\",\"name\":\"D12点名册课程\",\"credits\":3.0"
                                + ",\"hours\":48,\"category\":\"必修\",\"semester\":\"2026-2027-1\""
                                + ",\"capacity\":60,\"teacherId\":" + teacherId + ",\"description\":\"\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
    }

    private void createAccount(String username, Role role, Long refId) {
        accountRepository.findByUsername(username).ifPresent(accountRepository::delete);
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode("Passw0rd"));
        account.setRole(role);
        account.setRefId(refId);
        account.setStatus(1);
        accountRepository.save(account);
        usernames.add(username);
    }

    private void createAccount(String username, Role role) {
        createAccount(username, role, null);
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
