package com.fjut.jw.student.internal.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * B-11 演示种子数据(仅 dev profile + 显式开关,不进入 Flyway 生产迁移):
 * 3 学院(01 计算机/02 经济/03 外语,V7001 主数据)× 10 专业 × 6 年级(2020/2021 延毕,2022~2025 在读)
 * × 2 班 × 35 人 = 12600 学生 + 200 教师(01:80/02:60/03:60,T+学院号+专业号+入职年份+流水) + 5 管理员(A00001~A00005,V7004 约定)
 * + 全部账户(username=学号/工号/A号,统一演示密码 12345678a)。
 * 编号统一 14 位口径:学生 S+学院号(2)+专业号(4)+入学年份(4)+流水(3),教师 T+学院号(2)+专业号(4)+入职年份(4)+流水(3)。
 * 触发方式:dev profile 下设置 jw.seed.enabled=true(环境变量 JW_SEED_ENABLED 或启动参数),默认不执行。
 * 幂等:以首个种子学号账户是否已存在为标记,重复触发直接跳过;
 * 写入用 JdbcTemplate 批量提交(不经模块 repository,避免跨模块类型依赖),BCrypt 摘要仅计算一次。
 */
@Component
@Profile("dev")
@ConditionalOnProperty(name = "jw.seed.enabled", havingValue = "true")
public class SeedDataRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedDataRunner.class);

    /** 年级:2020/2021 为延毕(超出 4 年学制),2022~2025 在读 */
    private static final int[] GRADE_YEARS = {2020, 2021, 2022, 2023, 2024, 2025};
    /** 每专业每年级 2 个班,每班 35 人 */
    private static final int CLASSES_PER_GRADE = 2;
    private static final int STUDENTS_PER_CLASS = 35;
    /** 教师按学院分配:01 计算机 80 / 02 经济 60 / 03 外语 60(任务书 B-12 口径) */
    private static final int[] TEACHER_COUNTS = {80, 60, 60};
    /** 统一演示密码(全部种子账户一致),BCrypt 摘要只计算一次 */
    private static final String SEED_PASSWORD = "12345678a";
    /** 种子教师统一入职年份:参与 14 位工号(T+学院号+专业号+年份+流水) */
    private static final int TEACHER_HIRE_YEAR = 2020;

    /** 姓氏池(30)与名字单字池(36):姓×单字 + 姓×双字组合,容量 30×(36+36×36) 远大于 12600 */
    private static final String SURNAMES = "王李张刘陈杨赵黄周吴徐孙马朱胡郭何林罗高郑梁谢宋唐许韩冯邓曹彭";
    private static final String GIVEN_CHARS = "伟芳娜秀敏静丽强磊军洋勇艳杰娟涛明超霞平刚桂华建文军辉力广鑫博宇浩轩晨曦雨泽";

    /** 主数据行(与 V7001 种子一致;college 00 为教务处哨兵,不参与学生/教师归属) */
    private record CollegeSeed(Long id, String collegeNo, String name) {
    }

    private record MajorSeed(Long id, String majorNo, String name, Long collegeId, String collegeNo) {
    }

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public SeedDataRunner(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        String firstStudentNo = firstSeedStudentNo();
        Integer exists = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_account WHERE username = ?", Integer.class, firstStudentNo);
        if (exists != null && exists > 0) {
            log.info("[B-11 种子] 检测到种子数据已存在(标记账户 {}),跳过执行", firstStudentNo);
            return;
        }
        long start = System.currentTimeMillis();
        List<CollegeSeed> colleges = jdbcTemplate.query(
                "SELECT id, college_no, name FROM college WHERE college_no <> '00' ORDER BY college_no",
                (rs, i) -> new CollegeSeed(rs.getLong("id"), rs.getString("college_no"), rs.getString("name")));
        List<MajorSeed> majors = jdbcTemplate.query(
                "SELECT m.id, m.major_no, m.name, m.college_id, c.college_no FROM major m "
                        + "JOIN college c ON c.id = m.college_id ORDER BY m.major_no",
                (rs, i) -> new MajorSeed(rs.getLong("id"), rs.getString("major_no"),
                        rs.getString("name"), rs.getLong("college_id"), rs.getString("college_no")));

        String passwordHash = passwordEncoder.encode(SEED_PASSWORD);
        int adminCount = seedAdmins(passwordHash);
        int teacherCount = seedTeachers(colleges, majors, passwordHash);
        int studentCount = seedStudents(majors, passwordHash);

        long cost = System.currentTimeMillis() - start;
        log.info("[B-11 种子] 完成:管理员 {} + 教师 {} + 学生 {},共 {} 个账户,耗时 {} ms",
                adminCount, teacherCount, studentCount, adminCount + teacherCount + studentCount, cost);
    }

    /** 首个种子学号(2020 级 01 学院 0101 专业流水 001),作为幂等标记 */
    private String firstSeedStudentNo() {
        return "S" + "01" + "0101" + GRADE_YEARS[0] + "001";
    }

    /** 5 个管理员:A00001~A00005(学院位 00=校级教务处),ref_id 为空 */
    private int seedAdmins(String passwordHash) {
        List<Object[]> rows = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            rows.add(new Object[]{"A0000" + i, passwordHash, "ADMIN", null, "教务管理员" + i, 1});
        }
        jdbcTemplate.batchUpdate("INSERT INTO user_account (username, password_hash, role, ref_id, display_name, status) "
                + "VALUES (?, ?, ?, ?, ?, ?)", rows);
        return rows.size();
    }

    /**
     * 200 教师:T+学院号(2)+专业号(4)+入职年份(4)+流水(3),按 01:80/02:60/03:60 分配;
     * 专业取本学院号最小的专业(major_no 升序首个),入职时间统一 TEACHER_HIRE_YEAR,major_id/hire_date 一并落库。
     */
    private int seedTeachers(List<CollegeSeed> colleges, List<MajorSeed> majors, String passwordHash) {
        List<Object[]> teacherRows = new ArrayList<>();
        List<Object[]> accountRows = new ArrayList<>();
        String[] titles = {"助教", "讲师", "副教授", "教授"};
        int seq = 0;
        for (int c = 0; c < colleges.size() && c < TEACHER_COUNTS.length; c++) {
            CollegeSeed college = colleges.get(c);
            MajorSeed major = majors.stream()
                    .filter(m -> college.id().equals(m.collegeId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("学院 " + college.collegeNo() + " 无专业主数据,无法生成教师工号"));
            LocalDate hireDate = LocalDate.of(TEACHER_HIRE_YEAR, 9, 1);
            for (int i = 1; i <= TEACHER_COUNTS[c]; i++) {
                seq++;
                String teacherNo = "T" + college.collegeNo() + major.majorNo() + TEACHER_HIRE_YEAR
                        + String.format("%03d", i);
                String name = seedName(seq);
                String gender = seq % 2 == 0 ? "女" : "男";
                String title = titles[i % titles.length];
                teacherRows.add(new Object[]{teacherNo, name, gender, title, college.name(),
                        college.name() + "专任教师", college.id(), major.id(), hireDate});
                accountRows.add(new Object[]{teacherNo, passwordHash, "TEACHER", teacherNo, name, 1});
            }
        }
        jdbcTemplate.batchUpdate("INSERT INTO teacher (teacher_no, name, gender, title, department, "
                + "qualification, college_id, major_id, hire_date) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", teacherRows);
        jdbcTemplate.batchUpdate("INSERT INTO user_account (username, password_hash, role, ref_id, display_name, status) "
                + "VALUES (?, ?, ?, (SELECT id FROM teacher WHERE teacher_no = ?), ?, ?)", accountRows);
        return teacherRows.size();
    }

    /**
     * 12600 学生:专业 × 年级 × 2 班 × 35 人;
     * 学号 14 位=S+学院号(2)+专业号(4)+入学年份(4)+流水(3),流水按专业×年级内 (班次-1)*班额+班内序号 连续编号。
     */
    private int seedStudents(List<MajorSeed> majors, String passwordHash) {
        List<Object[]> studentRows = new ArrayList<>();
        List<Object[]> accountRows = new ArrayList<>();
        int seq = 0;
        for (MajorSeed major : majors) {
            for (int grade : GRADE_YEARS) {
                String status = grade <= 2021 ? "延毕" : "在读";
                LocalDate enrollDate = LocalDate.of(grade, 9, 1);
                for (int classSeq = 1; classSeq <= CLASSES_PER_GRADE; classSeq++) {
                    for (int no = 1; no <= STUDENTS_PER_CLASS; no++) {
                        seq++;
                        String studentNo = "S" + major.collegeNo() + major.majorNo() + grade
                                + String.format("%03d", (classSeq - 1) * STUDENTS_PER_CLASS + no);
                        String name = seedName(seq);
                        String gender = seq % 2 == 0 ? "女" : "男";
                        String className = major.majorNo() + "-" + grade + "-" + classSeq;
                        studentRows.add(new Object[]{studentNo, name, gender, className, major.name(),
                                grade, status, enrollDate, major.collegeId(), major.id()});
                        accountRows.add(new Object[]{studentNo, passwordHash, "STUDENT", studentNo, name, 1});
                    }
                }
            }
        }
        jdbcTemplate.batchUpdate("INSERT INTO student (student_no, name, gender, class_name, major, "
                + "grade_year, status, enroll_date, college_id, major_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                studentRows);
        jdbcTemplate.batchUpdate("INSERT INTO user_account (username, password_hash, role, ref_id, display_name, status) "
                + "VALUES (?, ?, ?, (SELECT id FROM student WHERE student_no = ?), ?, ?)", accountRows);
        return studentRows.size();
    }

    /** 确定性姓名:姓(30)×名(36 单字/36×36 双字)组合,同序号恒同名;账号唯一性由学号/工号保证 */
    private String seedName(int seq) {
        int surnameIdx = seq % SURNAMES.length();
        int givenIdx = (seq / SURNAMES.length()) % (GIVEN_CHARS.length() * GIVEN_CHARS.length());
        char first = GIVEN_CHARS.charAt(givenIdx % GIVEN_CHARS.length());
        int secondIdx = givenIdx / GIVEN_CHARS.length();
        if (secondIdx == 0) {
            return SURNAMES.charAt(surnameIdx) + String.valueOf(first);
        }
        return SURNAMES.charAt(surnameIdx) + String.valueOf(first) + GIVEN_CHARS.charAt(secondIdx - 1);
    }
}
