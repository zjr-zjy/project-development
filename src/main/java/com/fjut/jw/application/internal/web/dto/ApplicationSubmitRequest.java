package com.fjut.jw.application.internal.web.dto;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 六类申请提交请求(D-10)。
 * type 为 1 位类别码(X/T/Y/C/R/M);payload 为对应类型的结构化 JSON,
 * 由 ApplicationSubmitService 按类别 schema 校验后原样落库。
 */
public record ApplicationSubmitRequest(
        String type,
        JsonNode payload
) {
}
