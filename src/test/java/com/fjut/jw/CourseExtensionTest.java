package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.internal.model.UserAccount;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.CollegeApi;
import com.fjut.jw.student.CollegeDto;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * C-10 教学班号与 K 课程号自测:教学班号 = 学期-学院号-专业号-序号(同学期同专业跨课程递增,
 * 不同学期重计);K 课程号 = K+学院号+性质码+流水号(7 位,同学期同学院同性质码重计,性质码分流水);
 * 存量兼容(手填课程号/不带学院专业 → 教学班号为 null);校验边界(学院专业不成对/不存在/
 * 不匹配/性质无映射/课程号空且无学院均 9000);唯一键 uk_course_teaching_class_no 并发兜底。
 * 学期使用 2099-2098-x 专用段隔离共享数据,前后双向清理,保证幂等可重跑。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CourseExtensionTest {

    private static final String SEMESTER_1 = "2099-2098-1";
    private static final String SEMESTER_2 = "2099-2098-2";

    /** 本测试类固定课程编号(含唯一键探测编号),重跑前先清理残留,保证幂等 */
    private static final List<String> FIXED_COURSE_NOS =
            List.of("CS210", "CS211", "CS212", "CS213", "CS214", "CS215", "K99X999");
    /** 01 学院空闲段(B-12 工号规则 T+学院位+流水,种子段为 T01001~T01080) */
    private static final String FIXED_TEACHER_NO = "T01105";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private TeacherRepository teacherRepository;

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

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<String> createdUsernames = new ArrayList<>();

    private MockHttpSession adminSession;
    private Long college01Id;
    private Long major0101Id;
    private Long major0201Id;
    private long teacherId;

    @BeforeEach
    void setUp() throws Exception {
        cleanLeftover();
        createdCourseIds.clear();
        createdUsernames.clear();
        college01Id = Long.parseLong(college("01").id());
        major0101Id = Long.parseLong(major("0101").id());
        major0201Id = Long.parseLong(major("0201").id());
        createAccount("admin_c10", "Passw0rd", Role.ADMIN);
        adminSession = login("admin_c10", "Passw0rd");
        teacherId = createTeacher(FIXED_TEACHER_NO, "教学班陈老师");
    }

    @AfterEach
    void cleanup() {
        cleanLeftover();
        createdCourseIds.forEach(courseRepository::deleteById);
        createdUsernames.forEach(username ->
                accountRepository.findByUsername(username).ifPresent(accountRepository::delete));
        accountRepository.findByUsername("admin_c10").ifPresent(accountRepository::delete);
    }

    /** 清理固定编号课程、专用学期课程与自动工号教师残留(课程/教师/教师账号三处) */
    private void cleanLeftover() {
        List<String> semesters = List.of(SEMESTER_1, SEMESTER_2);
        courseRepository.findAll().stream()
                .filter(c -> FIXED_COURSE_NOS.contains(c.getCourseNo())
                        || semesters.contains(c.getSemester()))
                .forEach(courseRepository::delete);
        // 教师与联动账户按自动工号前缀(T+01+专业号+2026)清理,防重跑残留
        String teacherPrefix = "T01" + csMajor().majorNo() + "2026";
        teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().startsWith(teacherPrefix))
                .forEach(teacherRepository::delete);
        accountRepository.findAll().stream()
                .filter(a -> a.getUsername().startsWith(teacherPrefix))
                .forEach(accountRepository::delete);
    }

    /** 教学班号生成:同学期同专业跨课程递增(1→2),不同学期重计(1) */
    @Test
    void teachingClassNo_sequencePerSemesterAndMajor() throws Exception {
        long first = createCourse(body("CS210", "Java 程序设计", SEMESTER_1, college01Id, major0101Id));
        mockMvc.perform(get("/api/courses/" + first).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.teachingClassNo").value("2099-2098-1-01-0101-1"))
                .andExpect(jsonPath("$.data.collegeId").value(String.valueOf(college01Id)))
                .andExpect(jsonPath("$.data.majorId").value(String.valueOf(major0101Id)));

        long second = createCourse(body("CS211", "数据结构", SEMESTER_1, college01Id, major0101Id));
        mockMvc.perform(get("/api/courses/" + second).session(adminSession))
                .andExpect(jsonPath("$.data.teachingClassNo").value("2099-2098-1-01-0101-2"));

        long otherSemester = createCourse(body("CS212", "操作系统", SEMESTER_2, college01Id, major0101Id));
        mockMvc.perform(get("/api/courses/" + otherSemester).session(adminSession))
                .andExpect(jsonPath("$.data.teachingClassNo").value("2099-2098-2-01-0101-1"));
    }

    /** K 课程号生成:K+学院号+性质码+流水号(7 位),同学期同学院同性质码重计,性质码分流水 */
    @Test
    void courseNo_kRule_generation() throws Exception {
        String first = createAutoCourseNo(body(null, "大学物理", SEMESTER_1, college01Id, null, "必修"));
        assertThat(first).isEqualTo("K01A001");

        String second = createAutoCourseNo(body(null, "高等数学", SEMESTER_1, college01Id, null, "必修"));
        assertThat(second).isEqualTo("K01A002");

        String limited = createAutoCourseNo(body(null, "软件工程导论", SEMESTER_1, college01Id, null, "限选"));
        assertThat(limited).isEqualTo("K01B001");

        String nextSemester = createAutoCourseNo(body(null, "线性代数", SEMESTER_2, college01Id, null, "必修"));
        assertThat(nextSemester).isEqualTo("K01A001");
    }

    /** 存量兼容:手填课程号 + 不带学院专业,教学班号/学院/专业为 null,一期口径不变 */
    @Test
    void legacyForm_courseNoGiven_noTeachingClass() throws Exception {
        long id = createCourse(body("CS213", "Web 开发基础", SEMESTER_1, null, null));
        mockMvc.perform(get("/api/courses/" + id).session(adminSession))
                .andExpect(jsonPath("$.data.courseNo").value("CS213"))
                .andExpect(jsonPath("$.data.teachingClassNo").isEmpty())
                .andExpect(jsonPath("$.data.collegeId").isEmpty())
                .andExpect(jsonPath("$.data.majorId").isEmpty());
    }

    /** 校验边界:课程号空且无学院/学院专业不成对/学院或专业不存在/归属不匹配/性质无映射,均 9000 */
    @Test
    void create_validations_9000() throws Exception {
        // 课程号为空且未指定开课学院
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "机器学习", SEMESTER_1, null, null))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 指定开课学院但未指定专业:合法(记录学院归口,教学班号不生成)
        long collegeOnly = createCourse(body("CS214", "编译原理", SEMESTER_1, college01Id, null));
        mockMvc.perform(get("/api/courses/" + collegeOnly).session(adminSession))
                .andExpect(jsonPath("$.data.collegeId").value(String.valueOf(college01Id)))
                .andExpect(jsonPath("$.data.teachingClassNo").isEmpty());

        // 只指定专业不指定学院
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "数据挖掘", SEMESTER_1, null, major0101Id))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 学院不存在
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "人工智能导论", SEMESTER_1, 99999L, major0101Id))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 专业不存在
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "大数据基础", SEMESTER_1, college01Id, 99999L))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 专业归属不匹配(0101 计算机学院 vs 0201 经济学院)
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "计量经济学", SEMESTER_1, college01Id, major0201Id))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));

        // 课程号为空且课程性质无性质码映射("选修"不在 A/B/X/S/G 映射)
        mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(null, "通识选修", SEMESTER_1, college01Id, null, "选修"))
                        .with(csrf().asHeader()))
                .andExpect(jsonPath("$.code").value(9000));
    }

    /** 唯一键兜底:uk_course_teaching_class_no 拒绝重复教学班号(并发竞态场景) */
    @Test
    void teachingClassNo_uniqueConstraint() throws Exception {
        createCourse(body("CS215", "软件体系结构", SEMESTER_1, college01Id, major0101Id));
        Course duplicate = new Course();
        duplicate.setCourseNo("K99X999");
        duplicate.setName("重复班号探测");
        duplicate.setCredits(new BigDecimal("1.0"));
        duplicate.setHours(16);
        duplicate.setCategory("任选");
        duplicate.setSemester(SEMESTER_1);
        duplicate.setCapacity(30);
        duplicate.setTeacherId(teacherId);
        duplicate.setTeachingClassNo("2099-2098-1-01-0101-1");
        assertThatThrownBy(() -> courseRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private CollegeDto college(String collegeNo) {
        return collegeApi.listAll().stream()
                .filter(c -> collegeNo.equals(c.collegeNo()))
                .findFirst()
                .orElseThrow();
    }

    private MajorDto major(String majorNo) {
        return majorApi.listAll().stream()
                .filter(m -> majorNo.equals(m.majorNo()))
                .findFirst()
                .orElseThrow();
    }

    /** 创建课程(手填或自动课程号),回读详情返回课程编号(创建响应仅含 id) */
    private String createAutoCourseNo(String json) throws Exception {
        long id = createCourse(json);
        MvcResult result = mockMvc.perform(get("/api/courses/" + id).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        return com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.courseNo");
    }

    /** 创建课程,返回课程 id */
    private long createCourse(String json) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/courses").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json)
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        createdCourseIds.add(id);
        return id;
    }

    private String body(String courseNo, String name, String semester,
                        Long collegeId, Long majorId) {
        return body(courseNo, name, semester, collegeId, majorId, "必修");
    }

    private String body(String courseNo, String name, String semester,
                        Long collegeId, Long majorId, String category) {
        return "{\"courseNo\":" + (courseNo == null ? "null" : "\"" + courseNo + "\"")
                + ",\"name\":\"" + name + "\",\"credits\":3.0,\"hours\":48"
                + ",\"category\":\"" + category + "\",\"semester\":\"" + semester + "\""
                + ",\"capacity\":60,\"teacherId\":" + teacherId
                + ",\"collegeId\":" + (collegeId == null ? "null" : collegeId)
                + ",\"majorId\":" + (majorId == null ? "null" : majorId) + "}";
    }

    private long createTeacher(String teacherNo, String name) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/teachers")
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"gender\":\"男\",\"collegeId\":" + college01Id
                                + ",\"majorId\":\"" + csMajor().id() + "\",\"hireDate\":\"2026-01-10\"}")
                        .with(csrf().asHeader()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        long id = Long.parseLong(com.jayway.jsonpath.JsonPath.read(
                result.getResponse().getContentAsString(), "$.data.id"));
        // 不传工号由后端自动生成(T+学院号+专业号+入职年份+流水),回读生成工号用于清理
        createdUsernames.add(teacherRepository.findById(id).orElseThrow().getTeacherNo());
        return id;
    }

    /** 01 学院首个专业懒加载缓存(工号自动生成归属与清理前缀) */
    private MajorDto csMajor() {
        if (csMajor == null) {
            csMajor = majorApi.listByCollegeNo("01").stream().findFirst().orElseThrow();
        }
        return csMajor;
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
