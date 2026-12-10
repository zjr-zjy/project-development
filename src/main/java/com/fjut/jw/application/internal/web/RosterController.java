package com.fjut.jw.application.internal.web;

import com.fjut.jw.application.internal.application.RosterService;
import com.fjut.jw.application.internal.web.dto.TeachingClassRosterDto;
import com.fjut.jw.shared.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 点名册接口(FR-APP,角色 D,D-12):GET /api/teaching-classes/{courseId}/roster。
 * 教师仅限本人任教课程(越权 403 同一期 roster 口径),管理员任意课程,学生禁查;
 * 名单仅含学号/姓名/班级,供前端点名册打印视图(D-13)。
 */
@RestController
public class RosterController {

    private final RosterService rosterService;

    public RosterController(RosterService rosterService) {
        this.rosterService = rosterService;
    }

    /**
     * 点名册:教学班信息 + 有效选课名单(仅"已选")。
     */
    @GetMapping("/api/teaching-classes/{courseId}/roster")
    public ApiResponse<TeachingClassRosterDto> roster(@PathVariable Long courseId) {
        return ApiResponse.ok(rosterService.roster(courseId));
    }
}
