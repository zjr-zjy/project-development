package com.fjut.jw.course;

import java.math.BigDecimal;

/**
 * 选课校验用课程信息(C-01 接口桩 DTO,字段即契约)。
 * 供角色 D 选课前校验:容量、已选人数、余量与开放状态;不返回课程简介等冗余字段。
 *
 * @param courseId      课程主键
 * @param name          课程名称
 * @param credits       学分
 * @param semester      学期
 * @param capacity      选课容量
 * @param selectedCount 已选人数
 * @param remaining     余量 = capacity - selected_count,实时计算不落库
 * @param status        课程状态:待开放/开放选课/已截止/已结课/停用
 * @param teacherId     任课教师主键
 */
public record CourseEnrollmentDto(Long courseId, String name, BigDecimal credits, String semester,
                                  Integer capacity, Integer selectedCount, Integer remaining,
                                  String status, Long teacherId) {
}
