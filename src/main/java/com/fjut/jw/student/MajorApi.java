package com.fjut.jw.student;

import java.util.List;

/**
 * 专业主数据公开 API(B-09)。
 * 供角色 C 教学班号生成(需专业号)、角色 D 申请档案字段等场景读取;
 * 实现在 student.internal。参数与返回值均为公开 DTO,不暴露 JPA 实体;major 表仅本模块可访问。
 */
public interface MajorApi {

    /**
     * 全部专业(30 个,含教育部代码对照),按专业号升序。
     */
    List<MajorDto> listAll();

    /**
     * 按学院号查询该学院专业列表,如 01 返回 0101~0110;按专业号升序。
     */
    List<MajorDto> listByCollegeNo(String collegeNo);

    /**
     * 按专业号查询,如 0101;不存在返回 null。
     */
    MajorDto getByNo(String majorNo);
}
