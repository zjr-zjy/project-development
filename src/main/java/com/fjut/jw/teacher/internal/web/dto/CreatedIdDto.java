package com.fjut.jw.teacher.internal.web.dto;

/**
 * 新增教师返回:新建教师主键。按 LA-01 契约,Long 型主键以字符串返回。
 */
public record CreatedIdDto(String id) {
}
