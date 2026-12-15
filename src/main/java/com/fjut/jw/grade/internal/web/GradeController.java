package com.fjut.jw.grade.internal.web;

import com.fjut.jw.grade.AdminGradeItemDto;
import com.fjut.jw.grade.AdminModifyResultDto;
import com.fjut.jw.grade.ClassStatisticsDto;
import com.fjut.jw.grade.CourseStatisticsDto;
import com.fjut.jw.grade.GradeRosterItemDto;
import com.fjut.jw.grade.GpaOverviewDto;
import com.fjut.jw.grade.MyGradesViewDto;
import com.fjut.jw.grade.TeacherClassOptionDto;
import com.fjut.jw.grade.internal.application.GradePublishService;
import com.fjut.jw.grade.internal.application.GradeQueryService;
import com.fjut.jw.grade.internal.application.GradeService;
import com.fjut.jw.grade.internal.application.GradeStatisticsService;
import com.fjut.jw.grade.internal.web.dto.AdminModifyRequest;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 成绩查询与录入发布接口(角色 E)。
 * E-04:名单(教师限本人课程/管理员不限,keyword+分页)、批量保存(仅教师);
 * E-05:发布(仅教师,录入期 6008 与完整性 6003 校验,@Audited 审计);
 * E-06:学生本人已发布成绩 /my(仅已发布,含绩点汇总)、管理员组合查询 /grades(@Audited 审计);
 * 学生本人成绩端点数据权限由会话确定;已发布成绩教师只读(6005);管理员修改留痕(E-07)、
 * /my/gpa 与统计(E-08/E-09)后续节点交付。
 */
@RestController
@RequestMapping("/api/grades")
public class GradeController {

    private final GradeService gradeService;
    private final GradePublishService gradePublishService;
    private final GradeQueryService gradeQueryService;
    private final GradeStatisticsService gradeStatisticsService;
    private final CurrentUserService currentUserService;

    public GradeController(GradeService gradeService,
                           GradePublishService gradePublishService,
                           GradeQueryService gradeQueryService,
                           GradeStatisticsService gradeStatisticsService,
                           CurrentUserService currentUserService) {
        this.gradeService = gradeService;
        this.gradePublishService = gradePublishService;
        this.gradeQueryService = gradeQueryService;
        this.gradeStatisticsService = gradeStatisticsService;
        this.currentUserService = currentUserService;
    }

    /**
     * 课程成绩名单(E-04/E-06):有效选课名单左连接成绩,按学号排序;
     * keyword 按学号/姓名模糊过滤,分页返回。updatedAt 供乐观锁回传。
     */
    @GetMapping("/course/{courseId}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<PageResult<GradeRosterItemDto>> roster(
            @PathVariable Long courseId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(gradeQueryService.rosterPage(
                courseId, currentUserService.currentUser(), keyword, page, size));
    }

    /**
     * 批量保存成绩(E-04):逐条校验(归属/已发布/选课有效/范围/版本)后单事务提交,
     * 任一条失败整批回滚;成功返回最新名单。
     */
    @PutMapping("/course/{courseId}/batch")
    @PreAuthorize("hasRole('TEACHER')")
    public ApiResponse<PageResult<GradeRosterItemDto>> batchSave(
            @PathVariable Long courseId,
            @Valid @RequestBody BatchGradeRequest request) {
        CurrentUserDto user = currentUserService.requireRole(Role.TEACHER);
        List<GradeRosterItemDto> roster = gradeService.batchSave(courseId, request, user);
        return ApiResponse.ok(PageResult.of(roster, roster.size(), 1, Math.max(roster.size(), 1)));
    }

    /**
     * 发布课程成绩(E-05):无请求体;校验课程归属、录入期与名单完整性,
     * 批量写入 published_at(状态保留原值);发布审计由 @Audited 记录。
     */
    @PostMapping("/course/{courseId}/publish")
    @PreAuthorize("hasRole('TEACHER')")
    @Audited(action = "GRADE_PUBLISH", objectType = "COURSE", objectId = "#courseId")
    public ApiResponse<PageResult<GradeRosterItemDto>> publish(@PathVariable Long courseId) {
        CurrentUserDto user = currentUserService.requireRole(Role.TEACHER);
        gradePublishService.publish(courseId, user);
        List<GradeRosterItemDto> roster = gradeService.roster(courseId, user);
        return ApiResponse.ok(PageResult.of(roster, roster.size(), 1, Math.max(roster.size(), 1)));
    }

    /**
     * 管理员修改已发布成绩(E-07,FR-GRD-02):原因必填(≥5 字),
     * 单事务完成版本校验(6004)、已发布校验(6009)、绩点重算与 grade_change_log 留痕;
     * 修改审计由 @Audited 记录。
     */
    @PatchMapping("/{gradeId}/admin-modify")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "GRADE_ADMIN_MODIFY", objectType = "GRADE", objectId = "#gradeId")
    public ApiResponse<AdminModifyResultDto> adminModify(@PathVariable Long gradeId,
                                                         @Valid @RequestBody AdminModifyRequest request) {
        return ApiResponse.ok(gradeService.adminModify(
                gradeId, request, currentUserService.requireRole(Role.ADMIN)));
    }

    /**
     * 课程成绩统计(E-09):平均分/最高分/最低分/及格率/分数段;
     * 口径与名单一致(已退不参与),教师仅限本人课程,管理员不限。
     */
    @GetMapping("/statistics/course/{courseId}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<CourseStatisticsDto> courseStatistics(@PathVariable Long courseId) {
        return ApiResponse.ok(gradeStatisticsService.courseStatistics(
                courseId, currentUserService.currentUser()));
    }

    /**
     * 班级成绩统计(E-09):班级+学期必填,按学生汇总(平均分均值/平均学分绩点均值/及格率);
     * 教师仅限本人课程范围。
     */
    @GetMapping("/statistics/class")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<ClassStatisticsDto> classStatistics(
            @RequestParam String className,
            @RequestParam String semester) {
        return ApiResponse.ok(gradeStatisticsService.classStatistics(
                className, semester, currentUserService.currentUser()));
    }

    /**
     * 教师任课班级选项(E-16 走查拍板):仅管理员,按教师(学期可选)返回其所带班级×学期
     * 组合,供班级统计的管理员差异化检索入口(先选教师→选班级→选学期→统计);
     * 教师视角限定本人课程无需本接口。数据经课程/名单/学籍 API 内存组合。
     */
    @GetMapping("/statistics/teacher-classes")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<java.util.List<TeacherClassOptionDto>> teacherClasses(
            @RequestParam Long teacherId,
            @RequestParam(required = false) String semester) {
        return ApiResponse.ok(gradeStatisticsService.teacherClasses(teacherId, semester));
    }

    /**
     * 成绩单导出(E-09,FR-GRD-03):仅管理员,xlsx 文件流(学号/姓名/班级/成绩/绩点/状态),
     * 布局留白(固定列宽+表头样式+冻结首行);导出审计由 @Audited 记录。
     */
    @GetMapping("/course/{courseId}/export")
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "GRADE_EXPORT", objectType = "COURSE", objectId = "#courseId")
    public org.springframework.http.ResponseEntity<byte[]> exportCourse(@PathVariable Long courseId) {
        byte[] workbook = gradeStatisticsService.exportCourseWorkbook(
                courseId, currentUserService.requireRole(Role.ADMIN));
        // 下载文件名中文化(界面英文清理):RFC 5987 编码,对齐选课名单导出先例
        String fileName = java.net.URLEncoder.encode(
                "课程成绩单_" + courseId + ".xlsx", java.nio.charset.StandardCharsets.UTF_8);
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename*=UTF-8''" + fileName)
                .header("Content-Type",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .body(workbook);
    }

    /**
     * 学生本人成绩(E-06):仅已发布(published_at 非空),学期可选过滤;
     * summary 为全部已发布成绩的绩点汇总(缺考/缓考不参与)。
     */
    @GetMapping("/my")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<MyGradesViewDto> my(
            @RequestParam(required = false) String semester,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        CurrentUserDto user = currentUserService.requireRole(Role.STUDENT);
        return ApiResponse.ok(gradeQueryService.myGrades(user.refId(), semester, page, size));
    }

    /**
     * 学生在校绩点总览(E-08):平均学分绩点 = Σ(绩点×学分) ÷ Σ学分,
     * 仅统计参与绩点的课程(已发布且已录入有分数);缺考/缓考/待录入/未发布不计入。
     */
    @GetMapping("/my/gpa")
    @PreAuthorize("hasRole('STUDENT')")
    public ApiResponse<GpaOverviewDto> myGpa() {
        CurrentUserDto user = currentUserService.requireRole(Role.STUDENT);
        return ApiResponse.ok(gradeQueryService.myGpaOverview(user.refId()));
    }

    /**
     * 管理员成绩组合查询(E-06):班级/课程/学期/关键字(学号、姓名)/状态过滤,
     * 数据权限仅管理员;每次查询写入审计(@Audited)。
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Audited(action = "GRADE_ADMIN_QUERY", objectType = "GRADE")
    public ApiResponse<PageResult<AdminGradeItemDto>> admin(
            @RequestParam(required = false) String className,
            @RequestParam(required = false) Long courseId,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(gradeQueryService.adminGrades(
                className, courseId, semester, keyword, status, page, size));
    }
}
