package com.fjut.jw.course.internal.web.dto;

import java.util.List;

/**
 * 学期配置列表项(C-09,管理员管理列表):配置行自身字段,不合并学期主数据;
 * 主数据合并视图见 SemesterConfigDetailDto(按学期码查询详情时返回)。
 */
public record SemesterConfigDto(Long id, String semesterCode, List<SectionTimeDto> sections) {
}
