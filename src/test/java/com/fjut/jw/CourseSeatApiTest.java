package com.fjut.jw;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.course.CourseEnrollmentDto;
import com.fjut.jw.course.OpenCourseDto;
import com.fjut.jw.course.OpenCourseQuery;
import com.fjut.jw.course.internal.model.Course;
import com.fjut.jw.course.internal.repository.CourseRepository;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.teacher.internal.model.Teacher;
import com.fjut.jw.teacher.internal.repository.TeacherRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-05 名额扣减/释放 API 自测:开放课程扣减递增、满员快速失败、非开放状态拒绝、
 * 释放不低于 0、getForEnrollment/getBasic/listOpenCourses 契约字段、并发扣减不超卖。
 */
@SpringBootTest
class CourseSeatApiTest {

    @Autowired
    private CourseApi courseApi;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private TeacherRepository teacherRepository;

    private final List<Long> createdCourseIds = new ArrayList<>();
    private final List<String> createdTeacherNos = new ArrayList<>();

    /** 本测试类使用的固定课程编号,重跑前先清理残留,保证幂等 */
    private static final List<String> TEST_COURSE_NOS = List.of(
            "CS701", "CS702", "CS703", "CS704", "CS705",
            "CS706", "CS707", "CS708", "CS709", "CS710", "CS711", "CS712", "CS713");

    @BeforeEach
    void setUp() {
        courseRepository.findAll().stream()
                .filter(c -> TEST_COURSE_NOS.contains(c.getCourseNo()))
                .forEach(courseRepository::delete);
        createdCourseIds.clear();
        createdTeacherNos.clear();
    }

    @AfterEach
    void cleanup() {
        createdCourseIds.forEach(courseRepository::deleteById);
        createdTeacherNos.forEach(no -> teacherRepository.findAll().stream()
                .filter(t -> t.getTeacherNo().equals(no))
                .forEach(teacherRepository::delete));
    }

    @Test
    void reserveSeat_incrementsWhenOpen() {
        long courseId = saveCourse("CS701", 30, "开放选课");

        assertThat(courseApi.reserveSeat(courseId)).isTrue();
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
        assertThat(courseApi.reserveSeat(courseId)).isTrue();
        assertThat(currentSelectedCount(courseId)).isEqualTo(2);
    }

    @Test
    void reserveSeat_failsFastWhenFull() {
        long courseId = saveCourse("CS702", 1, "开放选课");

        assertThat(courseApi.reserveSeat(courseId)).isTrue();
        assertThat(courseApi.reserveSeat(courseId)).isFalse();
        assertThat(currentSelectedCount(courseId)).isEqualTo(1);
    }

    @Test
    void reserveSeat_failsWhenCourseNotOpen() {
        long pendingId = saveCourse("CS704", 30, "待开放");
        long closedId = saveCourse("CS705", 30, "已截止");

        assertThat(courseApi.reserveSeat(pendingId)).isFalse();
        assertThat(courseApi.reserveSeat(closedId)).isFalse();
        assertThat(currentSelectedCount(pendingId)).isZero();
        assertThat(currentSelectedCount(closedId)).isZero();
    }

    @Test
    void releaseSeat_notBelowZero() {
        long courseId = saveCourse("CS706", 30, "开放选课");
        assertThat(courseApi.reserveSeat(courseId)).isTrue();

        assertThat(courseApi.releaseSeat(courseId)).isTrue();
        assertThat(currentSelectedCount(courseId)).isZero();

        // 已归零,再释放返回 false 且计数不变
        assertThat(courseApi.releaseSeat(courseId)).isFalse();
        assertThat(currentSelectedCount(courseId)).isZero();
    }

    @Test
    void getForEnrollment_contractFields() {
        long teacherId = saveTeacher("T0101032099011", "名额王老师");
        long courseId = saveCourse("CS707", 30, "开放选课", teacherId, "必修", "2026-2027-1");
        courseApi.reserveSeat(courseId);

        CourseEnrollmentDto dto = courseApi.getForEnrollment(courseId);
        assertThat(dto.courseId()).isEqualTo(courseId);
        assertThat(dto.name()).isEqualTo("名额过滤课程");
        assertThat(dto.semester()).isEqualTo("2026-2027-1");
        assertThat(dto.capacity()).isEqualTo(30);
        assertThat(dto.selectedCount()).isEqualTo(1);
        assertThat(dto.remaining()).isEqualTo(29);
        assertThat(dto.status()).isEqualTo("开放选课");
        assertThat(dto.teacherId()).isEqualTo(teacherId);
    }

    @Test
    void listOpenCourses_onlyOpenWithFilters() {
        long teacherId = saveTeacher("T0201032099001", "名额刘老师");
        long openMatchId = saveCourse("CS708", 30, "开放选课", teacherId, "选修", "2026-2027-2");
        long closedId = saveCourse("CS709", 30, "已截止", teacherId, "选修", "2026-2027-2");
        long otherNameId = saveCourse("CS710", "其他课程", 30, "开放选课", teacherId, "选修", "2026-2027-2");

        // 只返回开放选课课程
        PageResult<OpenCourseDto> all = courseApi.listOpenCourses(
                new OpenCourseQuery(null, null, null, null), 1, 10);
        assertThat(all.items()).extracting(OpenCourseDto::courseId)
                .contains(openMatchId)
                .doesNotContain(closedId);

        // keyword 匹配名称,不匹配的过滤掉
        PageResult<OpenCourseDto> byKeyword = courseApi.listOpenCourses(
                new OpenCourseQuery("名额过滤", null, null, null), 1, 10);
        assertThat(byKeyword.items()).extracting(OpenCourseDto::courseId)
                .contains(openMatchId)
                .doesNotContain(otherNameId);

        // teacherName 过滤:仅在职且姓名含关键字的教师
        PageResult<OpenCourseDto> byTeacher = courseApi.listOpenCourses(
                new OpenCourseQuery(null, "名额刘", null, null), 1, 10);
        assertThat(byTeacher.items()).allSatisfy(item -> assertThat(item.teacherName()).contains("名额刘"));

        // 类别 + 学期过滤,余量为实时计算(本测试未占用名额,余量=容量)
        PageResult<OpenCourseDto> byCategory = courseApi.listOpenCourses(
                new OpenCourseQuery(null, null, "选修", "2026-2027-2"), 1, 10);
        assertThat(byCategory.items()).allSatisfy(item -> {
            assertThat(item.category()).isEqualTo("选修");
            assertThat(item.semester()).isEqualTo("2026-2027-2");
            assertThat(item.remaining()).isEqualTo(item.capacity());
        });
    }

    @Test
    void getBasic_contractFields() {
        long teacherId = saveTeacher("T0201032099002", "名额陈老师");
        long courseId = saveCourse("CS712", 30, "开放选课", teacherId, "必修", "2026-2027-1");

        CourseBasicDto dto = courseApi.getBasic(courseId);
        assertThat(dto.courseId()).isEqualTo(courseId);
        assertThat(dto.courseNo()).isEqualTo("CS712");
        assertThat(dto.credits()).isEqualByComparingTo(new BigDecimal("3.0"));
        assertThat(dto.teacherName()).isEqualTo("名额陈老师");
    }

    @Test
    void concurrentReserve_noOversell() throws Exception {
        long courseId = saveCourse("CS713", 3, "开放选课");
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier barrier = new CyclicBarrier(threads);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                barrier.await();
                return courseApi.reserveSeat(courseId);
            }));
        }
        int success = 0;
        for (Future<Boolean> future : futures) {
            if (future.get()) {
                success++;
            }
        }
        pool.shutdown();

        assertThat(success).isEqualTo(3);
        assertThat(currentSelectedCount(courseId)).isEqualTo(3);
    }

    private int currentSelectedCount(long courseId) {
        return courseRepository.findById(courseId).orElseThrow().getSelectedCount();
    }

    private long saveTeacher(String teacherNo, String name) {
        Teacher teacher = new Teacher();
        teacher.setTeacherNo(teacherNo);
        teacher.setName(name);
        teacher.setGender("男");
        teacher.setDepartment("网络工程系");
        teacher = teacherRepository.save(teacher);
        createdTeacherNos.add(teacherNo);
        return teacher.getId();
    }

    private long saveCourse(String courseNo, int capacity, String status) {
        return saveCourse(courseNo, "名额校验课程", capacity, status, null, "必修", "2026-2027-1");
    }

    private long saveCourse(String courseNo, int capacity, String status, Long teacherId,
                            String category, String semester) {
        return saveCourse(courseNo, "名额过滤课程", capacity, status, teacherId, category, semester);
    }

    private long saveCourse(String courseNo, String name, int capacity, String status,
                            Long teacherId, String category, String semester) {
        Course course = new Course();
        course.setCourseNo(courseNo);
        course.setName(name);
        course.setCredits(new BigDecimal("3.0"));
        course.setHours(48);
        course.setCategory(category);
        course.setSemester(semester);
        course.setCapacity(capacity);
        course.setSelectedCount(0);
        course.setTeacherId(teacherId == null ? 1L : teacherId);
        course.setStatus(status);
        course = courseRepository.save(course);
        createdCourseIds.add(course.getId());
        return course.getId();
    }
}
