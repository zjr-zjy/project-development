package com.fjut.jw.enrollment.internal.web;

import com.fjut.jw.course.CourseApi;
import com.fjut.jw.enrollment.internal.application.EnrollmentQueryService;
import com.fjut.jw.enrollment.internal.application.EnrollmentService;
import com.fjut.jw.enrollment.internal.web.dto.AvailableCourseDto;
import com.fjut.jw.enrollment.internal.web.dto.DropResultDto;
import com.fjut.jw.enrollment.internal.web.dto.EnrollRequest;
import com.fjut.jw.enrollment.internal.web.dto.EnrollResultDto;
import com.fjut.jw.enrollment.internal.web.dto.MyEnrollmentDto;
import com.fjut.jw.enrollment.internal.web.dto.RosterItemDto;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 选课接口(FR-ENR-01~05,角色 D):可选课程查询 D-02、选课 D-03、退课 D-04、
 * 我的选课与名单/导出 D-05。
 * 学生端点(available/my/enroll/drop)仅学生;名单对教师与管理员开放(教师限本人课程);
 * 导出仅管理员并记录审计。方法级 @PreAuthorize 覆盖类级默认。
 */
@RestController
@RequestMapping("/api/enrollments")
@PreAuthorize("hasRole('STUDENT')")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;
    private final EnrollmentQueryService enrollmentQueryService;
    private final CourseApi courseApi;

    public EnrollmentController(EnrollmentService enrollmentService,
                                EnrollmentQueryService enrollmentQueryService,
                                CourseApi courseApi) {
        this.enrollmentService = enrollmentService;
        this.enrollmentQueryService = enrollmentQueryService;
        this.courseApi = courseApi;
    }

    /**
     * 可选课程查询(FR-ENR-01,D-02):名称/编号关键字、教师、类别、学期组合过滤,
     * 分页返回含容量、余量与本人已选标记。
     */
    @GetMapping("/available")
    public ApiResponse<PageResult<AvailableCourseDto>> available(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String teacherName,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String semester,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(enrollmentQueryService.availableCourses(
                keyword, teacherName, category, semester, page, size));
    }

    /**
     * 我的选课(FR-ENR-04,D-05):本人当前学期有效选课结果,semester 缺省取当前学期。
     */
    @GetMapping("/my")
    public ApiResponse<PageResult<MyEnrollmentDto>> my(
            @RequestParam(required = false) String semester,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(enrollmentQueryService.myEnrollments(semester, page, size));
    }

    /**
     * 课程选课名单(FR-ENR-05,D-05):教师仅限本人任教课程,管理员任意课程;
     * keyword 按学号/姓名模糊过滤。
     */
    @GetMapping("/course/{courseId}")
    @PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
    public ApiResponse<PageResult<RosterItemDto>> roster(
            @PathVariable Long courseId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(enrollmentQueryService.courseRoster(courseId, keyword, page, size));
    }

    /**
     * 名单导出(FR-ENR-05,D-05):仅管理员,xlsx 文件流(学号、姓名、班级、选课时间),记录审计日志;
     * 布局留白:固定列宽+表头加粗灰底居中+加大行高+首行冻结。
     */
    @GetMapping("/course/{courseId}/export")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "ENROLLMENT_EXPORT", objectType = "COURSE", objectId = "#courseId")
    public void exportRoster(@PathVariable Long courseId, HttpServletResponse response) throws IOException {
        List<RosterItemDto> roster = enrollmentQueryService.courseRosterForExport(courseId);
        String courseNo = courseApi.getBasic(courseId).courseNo();
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        // 审查修复(L7):Content-Disposition 提供带课程编号的下载文件名
        String fileName = URLEncoder.encode("选课名单-" + courseNo + ".xlsx", StandardCharsets.UTF_8);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fileName);
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("选课名单");
            int[] widths = {18, 12, 24, 24};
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
            String[] headers = {"学号", "姓名", "班级", "选课时间"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
                header.getCell(i).setCellStyle(headerStyle);
            }

            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            int rowIndex = 1;
            for (RosterItemDto item : roster) {
                Row row = sheet.createRow(rowIndex++);
                row.setHeightInPoints(20);
                row.createCell(0).setCellValue(item.studentNo());
                row.createCell(1).setCellValue(item.studentName());
                row.createCell(2).setCellValue(item.className());
                row.createCell(3).setCellValue(item.enrollTime() == null ? "" : item.enrollTime().format(fmt));
                for (int i = 0; i < 4; i++) {
                    row.getCell(i).setCellStyle(cellStyle);
                }
            }
            sheet.createFreezePane(0, 1);
            workbook.write(response.getOutputStream());
        }
        response.getOutputStream().flush();
    }

    /**
     * 提交选课(FR-ENR-02):body 为 { courseId };同一事务完成校验、占名额与写入。
     */
    @PostMapping
    public ApiResponse<EnrollResultDto> enroll(@Valid @RequestBody EnrollRequest request) {
        return ApiResponse.ok(enrollmentService.enroll(request.courseId()));
    }

    /**
     * 退课(FR-ENR-03,D-04):仅本人"已选"记录;退课窗口与成绩状态校验后
     * 在同一事务内释放名额并保留已退记录。
     */
    @PostMapping("/{id}/drop")
    public ApiResponse<DropResultDto> drop(@PathVariable Long id) {
        return ApiResponse.ok(enrollmentService.drop(id));
    }
}
