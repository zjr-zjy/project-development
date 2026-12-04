package com.fjut.jw.student.internal.web.dto;

/**
 * 新增学生返回:新建学生主键。按 LA-01 契约,Long 型主键以字符串返回。
 */
public record CreatedIdDto(String id) {
}
