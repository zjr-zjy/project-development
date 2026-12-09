package com.fjut.jw.student;

/**
 * 专业主数据(B-09 公开 DTO,字段即契约)。
 *
 * @param id          主键(字符串,LA-01 契约)
 * @param majorNo     专业号,学院号(2位)+院内序号(2位),如 0101
 * @param name        专业名称
 * @param moeCode     教育部标准专业代码,如 080901
 * @param collegeId   所属学院主键(字符串)
 * @param collegeNo   所属学院号
 * @param collegeName 所属学院名称
 */
public record MajorDto(String id, String majorNo, String name, String moeCode,
                       String collegeId, String collegeNo, String collegeName) {
}
