package com.fjut.jw.student;

/**
 * 学籍公开 API(B-01 接口桩,契约于第 0 波冻结)。
 * 供角色 C/D/E 查询学籍状态与学生基本信息;实现在 student.internal,B-02 起提供。
 * 参数与返回值均为公开 DTO,不暴露 JPA 实体;student 表仅本模块可访问。
 */
public interface StudentApi {

    /**
     * 查询学籍状态,用于选课资格校验(仅"在读"可选课)。
     *
     * @param studentId 学生主键
     * @return exists=false 表示学生不存在,不抛异常
     */
    StudentStatusDto getStatus(Long studentId);

    /**
     * 返回学号、姓名、班级、专业,用于选课名单、成绩单与班级统计。
     */
    StudentBasicDto getBasic(Long studentId);

    /**
     * 校验学生记录是否存在,用于账户创建前校验。
     */
    boolean exists(Long studentId);

    /**
     * 按班级/专业号/年级组合查询在校(在读/延毕)学生集合(B-10 扩展,班级课表与点名册用,角色 C/D)。
     * 三个条件均为可选,但至少提供一个,全空抛 9000;专业号不存在抛 2015;按学号升序返回。
     */
    java.util.List<StudentRosterDto> listStudents(String className, String majorNo, Integer gradeYear);

    /**
     * 按学号查学生名册条目(C-12 扩展,学生课表身份映射),含主键 id;不存在返回 null,不抛异常。
     */
    StudentRosterDto getRosterByStudentNo(String studentNo);
}
