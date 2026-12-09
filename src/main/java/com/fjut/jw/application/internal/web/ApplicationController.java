package com.fjut.jw.application.internal.web;

import com.fjut.jw.application.internal.application.ApplicationSubmitService;
import com.fjut.jw.application.internal.web.dto.ApplicationSubmitRequest;
import com.fjut.jw.application.internal.web.dto.ApplicationSubmittedDto;
import com.fjut.jw.shared.common.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 申请提交接口(FR-APP,角色 D,D-10):POST /api/applications 六类申请提交。
 * URL 层不做角色限制(SecurityConfig 以 authenticated 兜底),
 * 管理员/学生发起不被拦截,由业务层统一返回 7004——这是 7004 可达性的前提;
 * 申请人仅教师的数据级校验在 ApplicationSubmitService 内落实。
 */
@RestController
@RequestMapping("/api/applications")
public class ApplicationController {

    private final ApplicationSubmitService submitService;

    public ApplicationController(ApplicationSubmitService submitService) {
        this.submitService = submitService;
    }

    /**
     * 提交申请(FR-APP,D-10):body 为 { type, payload };
     * 类型非法 7001,payload schema 校验缺失 7002,非教师发起 7004。
     */
    @PostMapping
    public ApiResponse<ApplicationSubmittedDto> submit(@RequestBody ApplicationSubmitRequest request) {
        return ApiResponse.ok(submitService.submit(request.type(), request.payload()));
    }
}
