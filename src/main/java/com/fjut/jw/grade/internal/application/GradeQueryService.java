package com.fjut.jw.grade.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.AdminGradeItemDto;
import com.fjut.jw.grade.GradeRosterItemDto;
import com.fjut.jw.grade.GpaOverviewDto;
import com.fjut.jw.grade.GpaSummaryDto;
import com.fjut.jw.grade.MyGradeItemDto;
import com.fjut.jw.grade.MyGradesViewDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentBasicDto;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 成绩查询(角色 E,E-06):学生本人、教师名单、管理员三类查询与数据权限过滤。
 * 学生仅见已发布成绩(published_at 非空),绩点汇总仅计"已发布且已录入(有分数)"的课程;
 * 教师名单复用 E-04 roster 并叠加关键字与分页;
 * 管理员查询以 grade 表为主数据,按"去重后的学生/课程"批量调 StudentApi/CourseApi 内存组合
 * (冻结契约无批量接口,首期数据量下可行;数据量增大后建议增补批量查询接口,见任务日志)。
 */
@Service
public class GradeQueryService {

    /** 分页上限(LA-01) */
    private static final int MAX_SIZE = 100;
    private static final String STATUS_ENTERED = "已录入";

    private final GradeService gradeService;
    private final GradeRepository gradeRepository;
    private final CourseApi courseApi;
    private final StudentApi studentApi;

    public GradeQueryService(GradeService gradeService,
                             GradeRepository gradeRepository,
                             CourseApi courseApi,
                             StudentApi studentApi) {
        this.gradeService = gradeService;
        this.gradeRepository = gradeRepository;
        this.courseApi = courseApi;
        this.studentApi = studentApi;
    }

    /**
     * 学生本人已发布成绩:学期可选过滤,按学期倒序、课程编号正序排序;
     * summary 基于"全部已发布成绩"而非当前页,学分绩点口径见 GpaSummaryDto。
     */
    public MyGradesViewDto myGrades(long studentId, String semester, int page, int size) {
        List<MyGradeItemDto> items = publishedItems(studentId, semester);
        GpaSummaryDto summary = buildSummary(items);
        List<MyGradeItemDto> pageItems = paginate(items, page, size);
        return new MyGradesViewDto(pageItems, items.size(), page, size, summary);
    }

    /**
     * 学生在校绩点总览(E-08,GET /api/grades/my/gpa):
     * 与 /my 的 summary 同口径 —— 仅"已发布且已录入(有分数)"的课程参与,
     * 平均学分绩点 = Σ(绩点×学分) ÷ Σ学分,分母不含未参与绩点的课程。
     */
    public GpaOverviewDto myGpaOverview(long studentId) {
        List<MyGradeItemDto> participating = publishedItems(studentId, null).stream()
                .filter(item -> STATUS_ENTERED.equals(item.status()) && item.score() != null)
                .toList();
        BigDecimal totalCredits = participating.stream()
                .map(MyGradeItemDto::credits)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(1, RoundingMode.HALF_UP);
        BigDecimal weighted = participating.stream()
                .map(item -> item.gradePoint().multiply(item.credits()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal average = totalCredits.compareTo(BigDecimal.ZERO) == 0
                ? null
                : weighted.divide(totalCredits, 2, RoundingMode.HALF_UP);
        return new GpaOverviewDto(average, totalCredits, participating.size());
    }

    /** 学生已发布成绩条目(学期可选过滤),按课程主键排序;绩点汇总与在校总览共用 */
    private List<MyGradeItemDto> publishedItems(long studentId, String semester) {
        List<Grade> publishedAll = gradeRepository.findByStudentId(studentId).stream()
                .filter(grade -> grade.getPublishedAt() != null)
                .toList();
        Map<Long, CourseBasicDto> courses = loadCourses(
                publishedAll.stream().map(Grade::getCourseId).collect(Collectors.toSet()));
        return publishedAll.stream()
                .filter(grade -> semester == null || semester.isBlank()
                        || courses.get(grade.getCourseId()).semester().equals(semester.trim()))
                .sorted(Comparator.comparing(Grade::getCourseId))
                .map(grade -> {
                    CourseBasicDto course = courses.get(grade.getCourseId());
                    return new MyGradeItemDto(course.courseNo(), course.name(), course.credits(),
                            grade.getScore(), grade.getGradePoint(), grade.getStatus(), course.semester(),
                            grade.getHomeworkScore(), grade.getRoutineScore(),
                            grade.getExperimentScore(), grade.getFinalScore());
                })
                .toList();
    }

    /**
     * 管理员成绩查询:班级/课程/学期/关键字/状态组合过滤。
     * 数据权限:仅管理员(控制器 @PreAuthorize);查询写入审计(控制器 @Audited)。
     * 排序:发布时间倒序(未发布在后),同批按成绩主键正序。
     */
    public PageResult<AdminGradeItemDto> adminGrades(String className, Long courseId, String semester,
                                                     String keyword, String status, int page, int size) {
        List<Grade> base;
        if (courseId != null) {
            base = gradeRepository.findByCourseId(courseId);
        } else if (status != null && !status.isBlank()) {
            base = gradeRepository.findByStatus(status.trim());
        } else {
            base = gradeRepository.findAll();
        }

        Set<Long> studentIds = base.stream().map(Grade::getStudentId).collect(Collectors.toSet());
        Map<Long, StudentBasicDto> students = loadStudents(studentIds);
        Map<Long, CourseBasicDto> courses = loadCourses(
                base.stream().map(Grade::getCourseId).collect(Collectors.toSet()));

        String keywordTrim = keyword == null ? null : keyword.trim();
        List<AdminGradeItemDto> items = new ArrayList<>();
        for (Grade grade : base) {
            StudentBasicDto student = students.get(grade.getStudentId());
            CourseBasicDto course = courses.get(grade.getCourseId());
            if (student == null || course == null) {
                continue;
            }
            if (className != null && !className.isBlank()
                    && !student.className().contains(className.trim())) {
                continue;
            }
            if (semester != null && !semester.isBlank()
                    && !semester.trim().equals(course.semester())) {
                continue;
            }
            if (keywordTrim != null && !keywordTrim.isBlank()
                    && !student.studentNo().contains(keywordTrim)
                    && !student.name().contains(keywordTrim)) {
                continue;
            }
            items.add(new AdminGradeItemDto(String.valueOf(grade.getId()),
                    student.studentNo(), student.name(), student.className(),
                    course.courseNo(), course.name(), course.credits(),
                    grade.getScore(), grade.getGradePoint(), grade.getStatus(), grade.getPublishedAt(),
                    course.semester(), grade.getUpdatedAt(),
                    grade.getHomeworkScore(), grade.getRoutineScore(),
                    grade.getExperimentScore(), grade.getFinalScore()));
        }
        items.sort(Comparator
                .comparing(AdminGradeItemDto::publishedAt,
                        Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(AdminGradeItemDto::gradeId));
        List<AdminGradeItemDto> pageItems = paginate(items, page, size);
        return PageResult.of(pageItems, items.size(), page, size);
    }

    /**
     * 教师课程成绩名单(分页版,E-06):复用 E-04 roster 全量数据,叠加学号/姓名关键字与分页。
     * 数据权限沿用 GradeService(教师仅本人课程,管理员不限)。
     */
    public PageResult<GradeRosterItemDto> rosterPage(Long courseId,
                                                     com.fjut.jw.shared.security.CurrentUserDto user,
                                                     String keyword, int page, int size) {
        List<GradeRosterItemDto> all = gradeService.roster(courseId, user);
        String keywordTrim = keyword == null ? null : keyword.trim();
        List<GradeRosterItemDto> filtered = all;
        if (keywordTrim != null && !keywordTrim.isBlank()) {
            filtered = all.stream()
                    .filter(item -> item.studentNo().contains(keywordTrim)
                            || item.studentName().contains(keywordTrim))
                    .toList();
        }
        List<GradeRosterItemDto> pageItems = paginate(filtered, page, size);
        return PageResult.of(pageItems, filtered.size(), page, size);
    }

    /** 绩点汇总:仅"已录入且有分数"的课程参与(发布口径由调用方过滤) */
    private GpaSummaryDto buildSummary(List<MyGradeItemDto> publishedItems) {
        List<MyGradeItemDto> participating = publishedItems.stream()
                .filter(item -> STATUS_ENTERED.equals(item.status()) && item.score() != null)
                .toList();
        BigDecimal totalCredits = participating.stream()
                .map(MyGradeItemDto::credits)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(1, RoundingMode.HALF_UP);
        BigDecimal weighted = participating.stream()
                .map(item -> item.gradePoint().multiply(item.credits()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        if (totalCredits.compareTo(BigDecimal.ZERO) == 0) {
            return new GpaSummaryDto(totalCredits, weighted, null);
        }
        BigDecimal average = weighted.divide(totalCredits, 2, RoundingMode.HALF_UP);
        return new GpaSummaryDto(totalCredits, weighted, average);
    }

    private <T> List<T> paginate(List<T> items, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        int from = (safePage - 1) * safeSize;
        if (from >= items.size()) {
            return List.of();
        }
        int to = Math.min(from + safeSize, items.size());
        return items.subList(from, to);
    }

    private Map<Long, CourseBasicDto> loadCourses(Set<Long> courseIds) {
        return courseIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toMap(Function.identity(), courseApi::getBasic));
    }

    private Map<Long, StudentBasicDto> loadStudents(Set<Long> studentIds) {
        return studentIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toMap(Function.identity(), studentApi::getBasic));
    }
}
