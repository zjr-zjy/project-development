package com.fjut.jw.course.internal.web.dto;

import java.util.List;

/**
 * 学期配置列表项(C-09,管理员管理列表):配置行自身字段,不合并学期主数据;
 * 主数据合并视图见 SemesterConfigDetailDto(按学期码查询详情时返回)。
 * collegeId 为空表示全局默认配置;collegeName 由 Service 经 CollegeApi 回填,孤儿行显示 "-"。
 */
public record SemesterConfigDto(Long id, String semesterCode, Long collegeId,
                                String collegeName, List<SectionTimeDto> sections) {
}
