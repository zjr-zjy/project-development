package com.fjut.jw.grade.internal.web;

import com.fjut.jw.grade.GradeRosterItemDto;
import com.fjut.jw.grade.internal.application.GradeService;
import com.fjut.jw.grade.internal.web.dto.BatchGradeRequest;
import com.fjut.jw.shared.common.ApiResponse;
import com.fjut.jw.shared.security.CurrentUserService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 成绩名单与批量保存接口(FR-GRD-01,角色 E,E-04,预开发)。
 * 名单:教师限本人课程,管理员不限;批量保存:仅教师,逐条校验单事务提交;
 * 6002 记录归属、6004 版本冲突、6005 已发布、6006 选课失效、6007 超过 100 条、6001 范围。
 * 发布(E-05)、本人成绩与管理员查询(E-06)、已发布修改留痕(E-07)在后续节点交付。
 */
@RestController
@RequestMapping("/api/grades")
public class GradeController {

    private final GradeService gradeService;
    private final CurrentUserService currentUserService;

    public GradeController(GradeService gradeService, CurrentUserService currentUserService) {
        this.gradeService = gradeService;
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
                courseId, request, currentUserService.requireRole(com.fjut.jw.shared.security.Role.TEACHER)));
    }
}
