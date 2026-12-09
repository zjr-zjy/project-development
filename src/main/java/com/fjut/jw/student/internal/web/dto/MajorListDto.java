package com.fjut.jw.student.internal.web.dto;

/**
 * 专业列表/详情项(B-09)。按 LA-01 契约,Long 型主键以字符串返回。
 */
public record MajorListDto(String id, String majorNo, String name, String moeCode,
                           String collegeId, String collegeNo, String collegeName) {
}
