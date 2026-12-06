package com.fjut.jw.grade;

import java.util.List;

/**
 * 学生本人成绩查询视图(E-06,公开 DTO)。
 * items 为当前页已发布成绩;summary 为全部已发布成绩(跨页)的绩点汇总。
 *
 * @param items   当前页成绩条目
 * @param total   已发布成绩总数
 * @param page    页码,从 1 开始
 * @param size    每页条数
 * @param summary 绩点汇总
 */
public record MyGradesViewDto(
        List<MyGradeItemDto> items,
        long total,
        int page,
        int size,
        GpaSummaryDto summary) {
}
