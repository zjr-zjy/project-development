package com.fjut.jw.student;

import java.util.List;

/**
 * 学院主数据公开 API(B-09)。
 * 供角色 C/D/E 读取学院编号与名称(排课归口、申请归口、统计展示);实现在 student.internal。
 * 参数与返回值均为公开 DTO,不暴露 JPA 实体;college 表仅本模块可访问。
 */
public interface CollegeApi {

    /**
     * 全部学院(含 00 校级教务处哨兵行),按学院号升序。
     */
    List<CollegeDto> listAll();

    /**
     * 按学院号查询,如 00/01/02/03;不存在返回 null。
     */
    CollegeDto getByNo(String collegeNo);
}
