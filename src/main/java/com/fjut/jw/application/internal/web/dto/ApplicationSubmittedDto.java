package com.fjut.jw.application.internal.web.dto;

/**
 * 提交成功返回(D-10):申请号按 SQ 规则生成,初始状态一律待审核。
 */
public record ApplicationSubmittedDto(
        String appId,
        String type,
        String status
) {
}
