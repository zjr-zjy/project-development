package com.fjut.jw.enrollment;

import java.util.List;

/**
 * 选课公开 API(D-01 接口桩,契约于第 0 波冻结)。
 * 供角色 C 课程人数重算、角色 E 成绩名单与选课校验;实现在 enrollment.internal,D-03/D-05 起提供。
 * 参数与返回值均为公开 DTO,不暴露 JPA 实体;enrollment 表仅本模块可访问。
 */
public interface EnrollmentApi {

    /**
     * 统计课程"已选"状态人数,供课程模块重算已选人数(C-04)。
     * 已退记录不计入。
     *
     * @param courseId 课程主键
     * @return 有效选课人数,课程无选课时返回 0
     */
    long countActiveByCourse(Long courseId);

    /**
     * 返回课程有效选课学生名单(仅 status='已选'),供成绩模块初始化与录入名单(E-03/E-04)。
     * 不返回手机号等敏感字段。
     */
    List<EnrollmentStudentDto> listActiveStudents(Long courseId);

    /**
     * 判断是否存在有效选课记录,供成绩录入与统计前校验选课有效性。
     */
    boolean isActive(Long studentId, Long courseId);
}
