package com.fjut.jw.student;

/**
 * 学籍状态查询结果(B-01 接口桩 DTO,字段即契约)。
 *
 * @param exists 学生记录是否存在
 * @param status 学籍状态:在读/休学/退学/毕业;不存在时为 null
 */
public record StudentStatusDto(boolean exists, String status) {
}
