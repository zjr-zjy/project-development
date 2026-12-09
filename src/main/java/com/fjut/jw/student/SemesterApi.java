package com.fjut.jw.student;

import java.util.List;

/**
 * 学期主数据公开 API(B-09)。
 * 供角色 C 学期配置与排课、角色 E 成绩统计等场景读取学期起止与周次;
 * 实现在 student.internal。参数与返回值均为公开 DTO,不暴露 JPA 实体;semester 表仅本模块可访问。
 */
public interface SemesterApi {

    /**
     * 全部学期,按学期码升序。
     */
    List<SemesterDto> listAll();

    /**
     * 当前学期(is_current=1);尚未维护时返回 null,由调用方按既有口径(如按日期推算)兜底。
     */
    SemesterDto getCurrent();

    /**
     * 按学期码查询,如 2026-2027-1;不存在返回 null。
     */
    SemesterDto getByCode(String semesterCode);
}
