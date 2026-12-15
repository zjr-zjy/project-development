package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.enrollment.EnrollmentSucceededEvent;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.grade.ReconcileResult;
import com.fjut.jw.grade.internal.application.GradeEventListener;
import com.fjut.jw.grade.internal.application.GradeReconcileService;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * E-03 选课事件消费自测(预开发,联调依赖 D-06):
 * 事件幂等初始化待录入成绩、重复投递不重复建记录、不覆盖已录入成绩、非法事件抛出触发重试、
 * 对账按课程补建缺失成绩且不修改已有成绩、重复对账不重复建。
 * 测试数据使用 910000+ 的测试专用主键段。
 */
@SpringBootTest
class GradeEventConsumeTest {

    private static final long TEST_ID_BASE = 910000L;

    /** 直插学生使用的新格式学号(S+学院01+专业0103+入学年份2099+流水),流水段为本类专用,避免与其他类冲突 */
    private static final String SEED_STUDENT_NO_1 = "S0101032099001";
    private static final String SEED_STUDENT_NO_2 = "S0101032099002";

    @Autowired
    private GradeEventListener gradeEventListener;

    @Autowired
    private GradeReconcileService gradeReconcileService;

    @Autowired
    private GradeRepository gradeRepository;

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private EnrollmentApi enrollmentApi;

    private final List<Long> gradeEnrollmentIds = new ArrayList<>();
    private final List<Long> enrollmentIds = new ArrayList<>();
    private final List<Long> courseIds = new ArrayList<>();
    private final List<Long> studentIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        // 先清成绩(测试专用 enrollment_id 段 + 对账用例落在真实选课 ID 上的成绩),再清被引用的选课/课程/学生
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ID_BASE);
        if (!enrollmentIds.isEmpty()) {
            gradeRepository.findByEnrollmentIdIn(enrollmentIds).forEach(gradeRepository::delete);
        }
        enrollmentIds.forEach(enrollmentRepository::deleteById);
        courseIds.forEach(courseRepository::deleteById);
        studentIds.forEach(studentRepository::deleteById);
    }

    @Test
    void event_createsPendingGrade_andRedeliveryIsIdempotent() {
        EnrollmentSucceededEvent event = new EnrollmentSucceededEvent(
                910101L, 910011L, 910001L, 910002L, LocalDateTime.now());

        gradeEventListener.onEnrollmentSucceeded(event);

        Grade grade = gradeRepository.findByEnrollmentId(910011L).orElseThrow();
        assertThat(grade.getStudentId()).isEqualTo(910001L);
        assertThat(grade.getCourseId()).isEqualTo(910002L);
        assertThat(grade.getStatus()).isEqualTo("待录入");
        assertThat(grade.getScore()).isNull();
        assertThat(grade.getGradePoint()).isNull();
        assertThat(grade.getPublishedAt()).isNull();

        // 重复投递:不重复建记录
        gradeEventListener.onEnrollmentSucceeded(event);
        assertThat(gradeRepository.findByEnrollmentIdIn(List.of(910011L))).hasSize(1);
    }

    @Test
    void event_doesNotOverwriteEnteredGrade() {
        Grade entered = new Grade();
        entered.setEnrollmentId(910012L);
        entered.setStudentId(910003L);
        entered.setCourseId(910004L);
        entered.setScore(new BigDecimal("88.5"));
        entered.setStatus("已录入");
        gradeRepository.save(entered);

        gradeEventListener.onEnrollmentSucceeded(new EnrollmentSucceededEvent(
                910102L, 910012L, 910003L, 910004L, LocalDateTime.now()));

        Grade after = gradeRepository.findByEnrollmentId(910012L).orElseThrow();
        assertThat(after.getStatus()).isEqualTo("已录入");
        assertThat(after.getScore()).isEqualByComparingTo("88.5");
        assertThat(gradeRepository.findByEnrollmentIdIn(List.of(910012L))).hasSize(1);
    }

    @Test
    void event_illegalPayload_throwsForRetry() {
        assertThatThrownBy(() -> gradeEventListener.onEnrollmentSucceeded(
                new EnrollmentSucceededEvent(910103L, null, 910005L, 910006L, LocalDateTime.now())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void reconcile_createsMissing_andNeverTouchesExisting() {
        // 造数:两个学生 + 一门课程 + 两条有效选课;teacher_id 无外键,可用占位值
        Student s1 = createStudent(SEED_STUDENT_NO_1, "对账甲");
        Student s2 = createStudent(SEED_STUDENT_NO_2, "对账乙");
        Course course = createCourse("GC9001");
        Enrollment e1 = createEnrollment(s1.getId(), course.getId());
        Enrollment e2 = createEnrollment(s2.getId(), course.getId());

        // e1 已有已录入成绩,e2 缺失;模拟 D-05 的名单契约
        Grade entered = new Grade();
        entered.setEnrollmentId(e1.getId());
        entered.setStudentId(s1.getId());
        entered.setCourseId(course.getId());
        entered.setScore(new BigDecimal("91.0"));
        entered.setStatus("已录入");
        gradeRepository.save(entered);
        gradeEnrollmentIds.add(e1.getId());

        when(enrollmentApi.listActiveStudents(course.getId())).thenReturn(List.of(
                new EnrollmentStudentDto(e1.getId(), s1.getId(), "3248937001", "对账甲", "网工2401"),
                new EnrollmentStudentDto(e2.getId(), s2.getId(), "3248937002", "对账乙", "网工2401")));

        ReconcileResult result = gradeReconcileService.reconcile(course.getId());

        assertThat(result.checked()).isEqualTo(2);
        assertThat(result.created()).isEqualTo(1);
        assertThat(result.failed()).isZero();

        // 已有成绩不被修改,缺失的补建为待录入
        Grade enteredAfter = gradeRepository.findByEnrollmentId(e1.getId()).orElseThrow();
        assertThat(enteredAfter.getStatus()).isEqualTo("已录入");
        assertThat(enteredAfter.getScore()).isEqualByComparingTo("91.0");
        Grade created = gradeRepository.findByEnrollmentId(e2.getId()).orElseThrow();
        assertThat(created.getStatus()).isEqualTo("待录入");
        assertThat(created.getScore()).isNull();

        // 重复对账:不重复建
        ReconcileResult second = gradeReconcileService.reconcile(course.getId());
        assertThat(second.created()).isZero();
        assertThat(gradeRepository.findByEnrollmentIdIn(List.of(e1.getId(), e2.getId()))).hasSize(2);
    }

    private Student createStudent(String studentNo, String name) {
        Student student = new Student();
        student.setStudentNo(studentNo);
        student.setName(name);
        student.setGender("男");
        student.setClassName("网工2401");
        student.setMajor("网络工程");
        student.setGradeYear(2024);
        student.setStatus("在读");
        student.setEnrollDate(LocalDate.of(2024, 9, 1));
        studentRepository.save(student);
        studentIds.add(student.getId());
        return student;
    }

    private Course createCourse(String courseNo) {
        Course course = new Course();
        course.setCourseNo(courseNo);
        course.setName("成绩对账课程");
        course.setCredits(new BigDecimal("3.0"));
        course.setHours(48);
        course.setCategory("必修");
        course.setSemester("2026-2027-1");
        course.setCapacity(60);
        course.setSelectedCount(0);
        course.setTeacherId(999901L);
        course.setStatus("已截止");
        courseRepository.save(course);
        courseIds.add(course.getId());
        return course;
    }

    private Enrollment createEnrollment(long studentId, long courseId) {
        Enrollment enrollment = new Enrollment();
        enrollment.setStudentId(studentId);
        enrollment.setCourseId(courseId);
        enrollment.setStatus("已选");
        enrollment.setEnrollTime(LocalDateTime.now());
        enrollmentRepository.save(enrollment);
        enrollmentIds.add(enrollment.getId());
        return enrollment;
    }
}
