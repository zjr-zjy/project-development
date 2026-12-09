package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 编辑学期配置请求(C-09):仅节次时间映射可改,学期码为资源路径不可修改。
 * 配置不存在返回 4012;映射为空或结构非法返回 9000。
 */
public record SemesterConfigUpdateRequest(@NotNull List<SectionTimeDto> sectionTimes) {
}
