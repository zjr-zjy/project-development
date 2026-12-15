package com.fjut.jw.grade.internal.application;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.course.CourseBasicDto;
import com.fjut.jw.enrollment.EnrollmentApi;
import com.fjut.jw.enrollment.EnrollmentStudentDto;
import com.fjut.jw.grade.ClassStatisticsDto;
import com.fjut.jw.grade.CourseStatisticsDto;
import com.fjut.jw.grade.CourseStatisticsDto.DistributionBucket;
import com.fjut.jw.grade.TeacherClassOptionDto;
import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentBasicDto;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 成绩统计(角色 E,E-09):课程统计与分数段、班级统计、成绩单导出。
 * 口径(任务书 6.5 + 注意事项,与名单一致):
 * (1) 课程统计以有效选课名单为基准,已退学生的成绩不参与;
 * (2) 分数类统计仅计"已录入且有分数"的记录(含未发布,便于教师发布前查看);
 * (3) 及格率分母 = 有分数记录数 + 缺考数(首期缺考计入不及格),缓考不计入分母;
 * (4) 分数段仅统计有分数记录:<60、60-69、70-79、80-89、90-100;
 * (5) 班级统计经 StudentApi/CourseApi 内存组合,不跨模块 JOIN;教师仅限本人课程;
 * (6) 导出仅管理员,记录审计,导出字段不含手机号/邮箱等敏感信息。
 */
@Service
public class GradeStatisticsService {

    private static final String STATUS_ENTERED = "已录入";
    private static final String STATUS_ABSENT = "缺考";
    private static final String STATUS_DEFERRED = "缓考";
    private static final BigDecimal PASS_LINE = new BigDecimal("60");
    private static final int SCALE_RATE = 4;
    private static final int SCALE_SCORE = 2;

    private final ObjectProvider<EnrollmentApi> enrollmentApiProvider;
    private final CourseApi courseApi;
    private final StudentApi studentApi;
    private final GradeRepository gradeRepository;

    public GradeStatisticsService(ObjectProvider<EnrollmentApi> enrollmentApiProvider,
                                  CourseApi courseApi,
                                  StudentApi studentApi,
                                  GradeRepository gradeRepository) {
        this.enrollmentApiProvider = enrollmentApiProvider;
        this.courseApi = courseApi;
        this.studentApi = studentApi;
        this.gradeRepository = gradeRepository;
    }

    /** 课程统计:名单为基准,已退不参与;教师仅限本人课程,管理员不限 */
    public CourseStatisticsDto courseStatistics(Long courseId, CurrentUserDto user) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        if (user.role() == Role.TEACHER && !course.teacherId().equals(user.refId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        Set<Long> activeEnrollmentIds = requireEnrollmentApi().listActiveStudents(courseId).stream()
                .map(EnrollmentStudentDto::enrollmentId)
                .collect(Collectors.toSet());
        List<Grade> grades = gradeRepository.findByCourseId(courseId).stream()
                .filter(grade -> activeEnrollmentIds.contains(grade.getEnrollmentId()))
                .toList();
        return buildCourseStatistics(grades);
    }

    /** 班级统计:班级 + 学期过滤 + 选课有效性过滤(名单一致),教师仅限本人课程;每名学生一票取均值 */
    public ClassStatisticsDto classStatistics(String className, String semester, CurrentUserDto user) {
        EnrollmentApi enrollmentApi = requireEnrollmentApi();
        // 单次查询全表后复用,避免三次 findAll 全表扫描(L10 审查修复)
        List<Grade> allGrades = gradeRepository.findAll();
        Map<Long, StudentBasicDto> students = loadStudents(
                allGrades.stream().map(Grade::getStudentId).collect(Collectors.toSet()));
        Map<Long, CourseBasicDto> courses = loadCourses(
                allGrades.stream().map(Grade::getCourseId).collect(Collectors.toSet()));

        // 选课有效性按(学生,课程)对缓存,避免重复调用名单接口
        Map<String, Boolean> activeCache = new LinkedHashMap<>();
        Map<Long, List<Grade>> byStudent = new LinkedHashMap<>();
        for (Grade grade : allGrades) {
            StudentBasicDto student = students.get(grade.getStudentId());
            CourseBasicDto course = courses.get(grade.getCourseId());
            if (student == null || course == null
                    || !className.trim().equals(student.className())
                    || !semester.trim().equals(course.semester())) {
                continue;
            }
            if (user.role() == Role.TEACHER && !course.teacherId().equals(user.refId())) {
                continue;
            }
            // 统计口径与名单一致:选课已失效(如已退)的成绩不参与
            boolean active = activeCache.computeIfAbsent(
                    grade.getStudentId() + ":" + grade.getCourseId(),
                    key -> enrollmentApi.isActive(grade.getStudentId(), grade.getCourseId()));
            if (!active) {
                continue;
            }
            byStudent.computeIfAbsent(grade.getStudentId(), key -> new ArrayList<>()).add(grade);
        }

        int studentCount = byStudent.size();
        List<BigDecimal> studentAvgScores = new ArrayList<>();
        List<BigDecimal> studentGpas = new ArrayList<>();
        int pass = 0;
        int fail = 0;
        for (List<Grade> grades : byStudent.values()) {
            List<BigDecimal> scores = scoresOf(grades);
            if (!scores.isEmpty()) {
                studentAvgScores.add(average(scores));
            }
            BigDecimal gpa = perStudentGpa(grades, courses);
            if (gpa != null) {
                studentGpas.add(gpa);
            }
            for (Grade grade : grades) {
                if (isScored(grade)) {
                    if (grade.getScore().compareTo(PASS_LINE) >= 0) {
                        pass++;
                    } else {
                        fail++;
                    }
                } else if (STATUS_ABSENT.equals(grade.getStatus())) {
                    fail++;
                }
            }
        }
        BigDecimal avgScore = studentAvgScores.isEmpty()
                ? null : average(studentAvgScores).setScale(SCALE_SCORE, RoundingMode.HALF_UP);
        BigDecimal avgGpa = studentGpas.isEmpty()
                ? null : average(studentGpas).setScale(SCALE_SCORE, RoundingMode.HALF_UP);
        int denominator = pass + fail;
        BigDecimal passRate = denominator == 0
                ? BigDecimal.ZERO.setScale(SCALE_RATE, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(pass).divide(BigDecimal.valueOf(denominator), SCALE_RATE, RoundingMode.HALF_UP);
        return new ClassStatisticsDto(studentCount, avgScore, avgGpa, passRate);
    }

    /**
     * 教师任课班级选项(E-16 走查拍板,仅管理员):按教师(学期可选)取其课程在修学生的
     * 学籍班级,与课程学期组合为 班级×学期 去重列表,供班级统计的管理员差异化检索入口;
     * 教师视角仍限定本人课程、走原有班级统计,不需要本入口。
     * 数据经 CourseApi/EnrollmentApi/StudentApi 内存组合,不跨模块 JOIN。
     */
    public List<TeacherClassOptionDto> teacherClasses(Long teacherId, String semester) {
        EnrollmentApi enrollmentApi = requireEnrollmentApi();
        Map<String, LinkedHashSet<String>> semestersByClass = new LinkedHashMap<>();
        for (CourseBasicDto course : courseApi.listByTeacher(teacherId, semester)) {
            for (EnrollmentStudentDto enrollment : enrollmentApi.listActiveStudents(course.courseId())) {
                StudentBasicDto student = studentApi.getBasic(enrollment.studentId());
                if (student == null || student.className() == null || student.className().isBlank()) {
                    continue;
                }
                semestersByClass.computeIfAbsent(student.className().trim(), key -> new LinkedHashSet<>())
                        .add(course.semester());
            }
        }
        List<TeacherClassOptionDto> options = new ArrayList<>();
        semestersByClass.forEach((className, semesters) ->
                semesters.forEach(sem -> options.add(new TeacherClassOptionDto(className, sem))));
        return options;
    }

    /**
     * 成绩单导出(E-09,仅管理员):名单左连接成绩,按学号排序,xlsx 工作簿;
     * 字段:学号、姓名、班级、成绩、绩点、状态(不含手机号/邮箱等敏感字段)。
     * 布局留白:固定列宽(服务器无 AWT 字体时 autoSize 会塌陷)+表头加粗灰底居中+加大行高+首行冻结。
     */
    public byte[] exportCourseWorkbook(Long courseId, CurrentUserDto user) {
        CourseBasicDto course = courseApi.getBasic(courseId);
        if (user.role() == Role.TEACHER && !course.teacherId().equals(user.refId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        List<EnrollmentStudentDto> students = requireEnrollmentApi().listActiveStudents(courseId);
        Map<Long, Grade> grades = gradeRepository
                .findByEnrollmentIdIn(students.stream().map(EnrollmentStudentDto::enrollmentId).toList())
                .stream()
                .collect(Collectors.toMap(Grade::getEnrollmentId, Function.identity()));

        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("成绩单");
            int[] widths = {18, 12, 22, 10, 10, 10};
            for (int i = 0; i < widths.length; i++) {
                sheet.setColumnWidth(i, widths[i] * 256);
            }

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            headerStyle.setAlignment(HorizontalAlignment.CENTER);
            headerStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            CellStyle cellStyle = workbook.createCellStyle();
            cellStyle.setVerticalAlignment(VerticalAlignment.CENTER);

            Row header = sheet.createRow(0);
            header.setHeightInPoints(22);
            String[] headers = {"学号", "姓名", "班级", "成绩", "绩点", "状态"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
                header.getCell(i).setCellStyle(headerStyle);
            }

            int rowIndex = 1;
            List<EnrollmentStudentDto> sorted = students.stream()
                    .sorted(Comparator.comparing(EnrollmentStudentDto::studentNo))
                    .toList();
            for (EnrollmentStudentDto student : sorted) {
                Grade grade = grades.get(student.enrollmentId());
                Row row = sheet.createRow(rowIndex++);
                row.setHeightInPoints(20);
                row.createCell(0).setCellValue(student.studentNo());
                row.createCell(1).setCellValue(student.studentName());
                row.createCell(2).setCellValue(student.className());
                row.createCell(3).setCellValue(grade == null || grade.getScore() == null
                        ? "" : grade.getScore().toPlainString());
                row.createCell(4).setCellValue(grade == null || grade.getGradePoint() == null
                        ? "" : grade.getGradePoint().toPlainString());
                row.createCell(5).setCellValue(grade == null ? "待录入" : grade.getStatus());
                for (int i = 0; i < 6; i++) {
                    row.getCell(i).setCellStyle(cellStyle);
                }
            }

            sheet.createFreezePane(0, 1);
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR);
        }
    }

    private CourseStatisticsDto buildCourseStatistics(List<Grade> grades) {
        List<BigDecimal> scores = scoresOf(grades);
        long absent = grades.stream().filter(g -> STATUS_ABSENT.equals(g.getStatus())).count();
        int scoredCount = scores.size();
        int pass = (int) scores.stream().filter(score -> score.compareTo(PASS_LINE) >= 0).count();
        BigDecimal avgScore = scores.isEmpty()
                ? null : average(scores).setScale(SCALE_SCORE, RoundingMode.HALF_UP);
        BigDecimal maxScore = scores.stream().max(BigDecimal::compareTo).orElse(null);
        BigDecimal minScore = scores.stream().min(BigDecimal::compareTo).orElse(null);
        int denominator = scoredCount + (int) absent;
        BigDecimal passRate = denominator == 0
                ? BigDecimal.ZERO.setScale(SCALE_RATE, RoundingMode.HALF_UP)
                : BigDecimal.valueOf(pass).divide(BigDecimal.valueOf(denominator), SCALE_RATE, RoundingMode.HALF_UP);

        String[] ranges = {"<60", "60-69", "70-79", "80-89", "90-100"};
        List<DistributionBucket> distribution = new ArrayList<>();
        for (String range : ranges) {
            int bucketCount = countBucket(scores, range);
            BigDecimal ratio = scoredCount == 0
                    ? BigDecimal.ZERO.setScale(SCALE_RATE, RoundingMode.HALF_UP)
                    : BigDecimal.valueOf(bucketCount).divide(BigDecimal.valueOf(scoredCount), SCALE_RATE, RoundingMode.HALF_UP);
            distribution.add(new DistributionBucket(range, bucketCount, ratio));
        }
        return new CourseStatisticsDto(scoredCount, avgScore, maxScore, minScore, passRate, distribution);
    }

    private int countBucket(List<BigDecimal> scores, String range) {
        return (int) scores.stream().filter(score -> inBucket(score, range)).count();
    }

    private boolean inBucket(BigDecimal score, String range) {
        return switch (range) {
            case "<60" -> score.compareTo(PASS_LINE) < 0;
            case "60-69" -> score.compareTo(PASS_LINE) >= 0 && score.compareTo(new BigDecimal("70")) < 0;
            case "70-79" -> score.compareTo(new BigDecimal("70")) >= 0 && score.compareTo(new BigDecimal("80")) < 0;
            case "80-89" -> score.compareTo(new BigDecimal("80")) >= 0 && score.compareTo(new BigDecimal("90")) < 0;
            case "90-100" -> score.compareTo(new BigDecimal("90")) >= 0;
            default -> false;
        };
    }

    /** 单个学生的平均学分绩点(参与绩点口径),无参与课程返回 null */
    private BigDecimal perStudentGpa(List<Grade> grades, Map<Long, CourseBasicDto> courses) {
        BigDecimal weighted = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (Grade grade : grades) {
            boolean participating = grade.getPublishedAt() != null
                    && STATUS_ENTERED.equals(grade.getStatus())
                    && grade.getScore() != null
                    && grade.getGradePoint() != null;
            if (!participating) {
                continue;
            }
            CourseBasicDto course = courses.get(grade.getCourseId());
            weighted = weighted.add(grade.getGradePoint().multiply(course.credits()));
            credits = credits.add(course.credits());
        }
        if (credits.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return weighted.divide(credits, 2, RoundingMode.HALF_UP);
    }

    private List<BigDecimal> scoresOf(List<Grade> grades) {
        return grades.stream()
                .filter(this::isScored)
                .map(Grade::getScore)
                .toList();
    }

    private boolean isScored(Grade grade) {
        return STATUS_ENTERED.equals(grade.getStatus()) && grade.getScore() != null;
    }

    private BigDecimal average(List<BigDecimal> values) {
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), SCALE_SCORE, RoundingMode.HALF_UP);
    }

    private Map<Long, CourseBasicDto> loadCourses(Set<Long> courseIds) {
        return courseIds.stream().distinct()
                .collect(Collectors.toMap(Function.identity(), courseApi::getBasic));
    }

    private Map<Long, StudentBasicDto> loadStudents(Set<Long> studentIds) {
        return studentIds.stream().distinct()
                .collect(Collectors.toMap(Function.identity(), studentApi::getBasic));
    }

    private EnrollmentApi requireEnrollmentApi() {
        EnrollmentApi enrollmentApi = enrollmentApiProvider.getIfAvailable();
        if (enrollmentApi == null) {
            throw new IllegalStateException("EnrollmentApi 实现尚未交付(D-05),成绩统计暂不可用");
        }
        return enrollmentApi;
    }
}
