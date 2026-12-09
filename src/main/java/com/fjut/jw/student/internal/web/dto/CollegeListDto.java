package com.fjut.jw.student.internal.web.dto;

/**
 * 学院列表/详情项(B-09)。按 LA-01 契约,Long 型主键以字符串返回。
 */
public record CollegeListDto(String id, String collegeNo, String name, String type) {
}
