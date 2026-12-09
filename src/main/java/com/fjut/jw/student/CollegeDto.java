package com.fjut.jw.student;

/**
 * 学院主数据(B-09 公开 DTO,字段即契约)。
 * type=教务处 表示校级教务处哨兵行(00),其余为学院。
 *
 * @param id        主键(字符串,LA-01 契约)
 * @param collegeNo 学院号,如 00/01/02/03
 * @param name      学院名称
 * @param type      学院/教务处
 */
public record CollegeDto(String id, String collegeNo, String name, String type) {
}
