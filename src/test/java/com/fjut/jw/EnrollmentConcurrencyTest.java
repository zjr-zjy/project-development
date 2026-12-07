package com.fjut.jw;

import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.enrollment.internal.application.EnrollmentService;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import com.fjut.jw.enrollment.internal.repository.EnrollmentRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.internal.repository.UserAccountRepository;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.internal.model.Student;
import com.fjut.jw.student.internal.repository.StudentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-08 并发与压力测试自测(分工 D 6.5/8.2 三类场景):
 * ①多人抢最后名额不超卖;②同一学生并发重复提交无重复记录;
 * ③退课后立即重选(并发重选)不新增行;并校验单次选课提交耗时满足 NFR-P-02(≤3 秒)。
 */
@SpringBootTest
class EnrollmentConcurrencyTest {

    @Autowired
    private EnrollmentService enrollmentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private UserAccountRepository accountRepository;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<Long> createdStudentIds = new ArrayList<>();
    private final List<String> createdStudentNos = new ArrayList<>();

    private static final List<String> TEST_COURSE_NOS = List.of("CS950", "CS951", "CS952");

    @BeforeEach
    void setUp() {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdStudentIds.clear();
        createdStudentNos.clear();
    }

    @AfterEach
    void cleanup() {
        // LE-01 集成修复后真实选课链路会同步创建待录入成绩行,成绩清理需覆盖全部测试选课
        jdbcTemplate.update("DELETE g FROM grade g JOIN enrollment e ON g.enrollment_id = e.id");
        enrollmentRepository.deleteAll();
        createdCourseIds.forEach(courseRepository::deleteById);
        createdStudentIds.forEach(studentRepository::deleteById);
        createdStudentNos.forEach(no -> studentRepository.findAll().stream()
                .filter(s -> s.getStudentNo().equals(no))
                .forEach(studentRepository::delete));
    }

    @Test
    void rushForLastSeats_noOversell() throws Exception {
        long courseId = saveCourse("CS950", 3);
        int threads = 10;
        List<Long> studentIds = createStudents(threads);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger capacityFull = new AtomicInteger();
        List<Long> durations = Collections.synchronizedList(new ArrayList<>());
        runConcurrently(threads, (index, barrier) -> {
            barrier.await();
            long start = System.nanoTime();
            try {
                asStudent(studentIds.get(index), () -> {
                    enrollmentService.enroll(courseId);
                    return null;
                });
                success.incrementAndGet();
            } catch (BusinessException e) {
                if (e.getErrorCode().getCode() == 5002) {
                    capacityFull.incrementAndGet();
                } else {
                    throw e;
                }
            } finally {
                durations.add((System.nanoTime() - start) / 1_000_000);
            }
        });

        // 恰好 3 人成功,其余全部 5002 余量不足;计数与记录一致,无超卖
        assertThat(success.get()).isEqualTo(3);
        assertThat(capacityFull.get()).isEqualTo(threads - 3);
        assertThat(currentSelectedCount(courseId)).isEqualTo(3);
        assertThat(enrollmentRepository.count()).isEqualTo(3);

        // NFR-P-02:单次选课提交不超过 3 秒
        assertThat(durations.stream().mapToLong(Long::longValue).max().orElse(0))
                .as("最慢一次选课提交耗时(ms)")
                .isLessThanOrEqualTo(3000);
    }

    @Test
    void sameStudentConcurrentSubmit_noDuplicateRecord() throws Exception {
        long courseId = saveCourse("CS951", 30);
        Long studentId = createStudents(1).get(0);

        AtomicInteger success = new AtomicInteger();
        AtomicInteger duplicated = new AtomicInteger();
        runConcurrently(2, (index, barrier) -> {
            barrier.await();
            try {
                asStudent(studentId, () -> {
                    enrollmentService.enroll(courseId);
                    return null;
                });
                success.incrementAndGet();
            } catch (BusinessException e) {
                int code = e.getErrorCode().getCode();
                if (code == 5004 || code == 5008) {
                    duplicated.incrementAndGet();
                } else {
                    throw e;
                }
            }
        });

        // 只有一条成功,另一条并发被唯一约束/预检拦截;记录恰好一条
        assertThat(success.get() + duplicated.get()).isEqualTo(2);
        assertThat(success.get()).isEqualTo(1);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
    }

    @Test
    void dropThenConcurrentReEnroll_reusesRowWithoutNewInsert() throws Exception {
        long courseId = saveCourse("CS952", 30);
        Long studentId = createStudents(1).get(0);

        // 首次选课 + 退课(enrollmentId 按接口规范以字符串返回)
        Long enrollmentId = Long.parseLong(asStudent(studentId,
                () -> enrollmentService.enroll(courseId).enrollmentId()));
        asStudent(studentId, () -> {
            enrollmentService.drop(enrollmentId);
            return null;
        });
        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus()).isEqualTo("已退");

        // 退课后立即并发重选(模拟双击):两笔并发只允许一笔成功,复用原记录
        AtomicInteger success = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<Long> reEnrollIds = new ArrayList<>();
        runConcurrently(2, (index, barrier) -> {
            barrier.await();
            try {
                Long id = Long.parseLong(asStudent(studentId,
                        () -> enrollmentService.enroll(courseId).enrollmentId()));
                synchronized (reEnrollIds) {
                    reEnrollIds.add(id);
                }
                success.incrementAndGet();
            } catch (BusinessException e) {
                int code = e.getErrorCode().getCode();
                if (code == 5004 || code == 5008) {
                    rejected.incrementAndGet();
                } else {
                    throw e;
                }
            }
        });

        assertThat(success.get() + rejected.get()).isEqualTo(2);
        assertThat(success.get()).isEqualTo(1);
        // 复用原记录:仍是同一条,无新增行
        assertThat(reEnrollIds).containsExactly(enrollmentId);
        assertThat(enrollmentRepository.count()).isEqualTo(1);
        assertThat(enrollmentRepository.findById(enrollmentId).orElseThrow().getStatus()).isEqualTo("已选");
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
    }

    /** 并发执行器:每个线程独立的 SecurityContext,全部就绪后同时放行 */
    private void runConcurrently(int threads, ConcurrentTask task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int index = i;
            futures.add(pool.submit(() -> {
                try {
                    task.run(index, barrier);
                } catch (Exception e) {
                    // 包装后重抛,由 future.get 透传给测试线程,未预期异常使测试失败
                    throw new RuntimeException(e);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }));
        }
        for (Future<?> future : futures) {
            future.get();
        }
        pool.shutdown();
    }

    /** 在指定学生身份下执行(服务层直调,绕过 HTTP 会话) */
    private <T> T asStudent(Long studentId, java.util.concurrent.Callable<T> action) throws Exception {
        SecurityContextHolder.setContext(new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken(
                        new CurrentUserDto(studentId, "stu" + studentId, "并发学生", Role.STUDENT, studentId),
                        null)));
        try {
            return action.call();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private List<Long> createStudents(int count) {
        List<Long> ids = new ArrayList<>();
        String no = String.valueOf(System.nanoTime()).substring(5);
        for (int i = 0; i < count; i++) {
            Student student = new Student();
            student.setStudentNo("CC" + no + i);
            student.setName("并发学生" + i);
            student.setGender("男");
            student.setClassName("网工2401");
            student.setMajor("网络工程");
            student.setGradeYear(2024);
            student.setEnrollDate(LocalDate.of(2024, 9, 1));
            student = studentRepository.save(student);
            ids.add(student.getId());
            createdStudentIds.add(student.getId());
            createdStudentNos.add(student.getStudentNo());
        }
        return ids;
    }

    private long saveCourse(String courseNo, int capacity) {
        Course course = new Course();
        course.setCourseNo(courseNo);
        course.setName("并发校验课程");
        course.setCredits(new BigDecimal("3.0"));
        course.setHours(48);
        course.setCategory("必修");
        course.setSemester("2026-2027-1");
        course.setCapacity(capacity);
        course.setSelectedCount(0);
        course.setTeacherId(1L);
        course.setStatus("开放选课");
        course = courseRepository.save(course);
        createdCourseIds.add(course.getId());
        return course.getId();
    }

    private int currentSelectedCount(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getSelectedCount();
    }

    @FunctionalInterface
    private interface ConcurrentTask {
        void run(int index, CyclicBarrier barrier) throws Exception;
    }
}
