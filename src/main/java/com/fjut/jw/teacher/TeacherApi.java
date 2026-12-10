package com.fjut.jw.teacher;

import java.util.List;

/**
 * 教师公开 API(B-01 接口桩,契约于第 0 波冻结)。
 * 供角色 C 查询任课教师候选与状态,角色 E 展示教师信息;实现在 teacher.internal,B-05 起提供。
 * 参数与返回值均为公开 DTO,不暴露 JPA 实体;teacher 表仅本模块可访问。
 */
public interface TeacherApi {

    /**
     * 返回状态正常(在职)的教师候选项,按院系、姓名排序,供课程设置任课教师。
     */
    List<TeacherOptionDto> listActiveOptions();

    /**
     * 返回工号、姓名、院系,供课程与成绩展示使用。
     */
    TeacherBasicDto getBasic(Long teacherId);

    /**
     * 校验教师是否可用于任课(存在且在职),课程保存与开放选课前调用。
     */
    boolean isActive(Long teacherId);

    /**
     * 按工号查在职教师(C-12 扩展,教师课表身份映射),含主键 id;不存在或已停用返回 null。
     */
    TeacherOptionDto getByTeacherNo(String teacherNo);
}
