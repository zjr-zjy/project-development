package com.fjut.jw.grade.internal.web;

import com.fjut.jw.grade.GradeRosterItemDto;
import com.fjut.jw.grade.internal.application.GradePublishService;
import com.fjut.jw.grade.internal.application.GradeService;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.shared.audit.Audited;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 成绩名单、批量保存与发布接口(角色 E)。
 * 名单(E-04):教师限本人课程,管理员不限;批量保存(E-04):仅教师;
 * 发布(E-05):仅教师,校验录入期(6008)与名单完整性(6003),写入 published_at 并记审计;
 * 已发布成绩教师只读(6005);学生本人成绩与管理员查询(E-06)、已发布修改留痕(E-07)后续节点交付。
 */
@RestController
@RequestMapping("/api/grades")
public class GradeController {

    private final GradeService gradeService;
    private final GradePublishService gradePublishService;
    private final CurrentUserService currentUserService;

    public GradeController(GradeService gradeService,
                           GradePublishService gradePublishService,
                           CurrentUserService currentUserService) {
        this.gradeService = gradeService;
        this.gradePublishService = gradePublishService;
        this.currentUserService = currentUserService;
    }

    /**
     * 课程成绩名单:有效选课名单左连接成绩记录,按学号排序,updatedAt 供乐观锁回传。
     */
    @GetMapping("/course/{courseId}")
    @PreAuthorize("hasAnyRole('TEACHER','ADMIN')")
    public ApiResponse<List<GradeRosterItemDto>> roster(@PathVariable Long courseId) {
        return ApiResponse.ok(gradeService.roster(courseId, currentUserService.currentUser()));
    }

    /**
     * 批量保存成绩:逐条校验(归属/已发布/选课有效/范围/版本)后单事务提交,
     * 任一条失败整批回滚;成功返回最新名单供前端刷新。
     */
    @PutMapping("/course/{courseId}/batch")
    @PreAuthorize("hasRole('TEACHER')")
    public ApiResponse<List<GradeRosterItemDto>> batchSave(@PathVariable Long courseId,
                                                           @Valid @RequestBody BatchGradeRequest request) {
        return ApiResponse.ok(gradeService.batchSave(
                courseId, request, currentUserService.requireRole(Role.TEACHER)));
    }

    /**
     * 发布课程成绩(FR-GRD-01/E-05):无请求体;服务端校验课程归属、录入期与名单完整性,
     * 批量写入 published_at(状态保留原值);发布审计由 @Audited 记录。
     */
    @PostMapping("/course/{courseId}/publish")
    @PreAuthorize("hasRole('TEACHER')")
    @Audited(action = "GRADE_PUBLISH", objectType = "COURSE", objectId = "#courseId")
    public ApiResponse<List<GradeRosterItemDto>> publish(@PathVariable Long courseId) {
        var user = currentUserService.requireRole(Role.TEACHER);
        gradePublishService.publish(courseId, user);
        return ApiResponse.ok(gradeService.roster(courseId, user));
    }
}
