package com.fjut.jw.course;

import com.fjut.jw.shared.common.PageResult;

/**
 * 课程公开 API(C-01 接口桩,契约于第 0 波冻结)。
 * 供角色 D 选课校验与名额占用/释放、角色 E 成绩与统计展示;实现在 course.internal,C-02/C-05/C-06 起提供。
 * 参数与返回值均为公开 DTO,不暴露 JPA 实体;course 表仅本模块可访问。
 */
public interface CourseApi {

    /**
     * 返回课程容量、已选人数、余量、状态、学期、学分与任课教师,供选课前校验。
     * 不返回课程简介等冗余字段。
     *
     * @param courseId 课程主键
     * @return 课程不存在时抛业务异常,由调用方事务回滚
     */
    CourseEnrollmentDto getForEnrollment(Long courseId);

    /**
     * 原子占用 1 个名额:条件更新 status='开放选课' 且 selected_count &lt; capacity。
     * 必须由角色 D 在选课事务内调用;返回 false 表示容量已满或课程不在开放状态。
     */
    boolean reserveSeat(Long courseId);

    /**
     * 释放 1 个名额:selected_count 不低于 0。退课时由角色 D 在同一事务内调用。
     */
    boolean releaseSeat(Long courseId);

    /**
     * 分页查询"开放选课"状态课程,含余量,供学生可选课程查询使用。
     * 余量为 capacity - selected_count 实时计算,不落库。
     */
    PageResult<OpenCourseDto> listOpenCourses(OpenCourseQuery query, int page, int size);

    /**
     * 返回课程编号、名称、学分、学期与任课教师,供角色 E 成绩与统计使用。
     */
    CourseBasicDto getBasic(Long courseId);

    /**
     * 按任课教师查询课程基本信息列表(E-16 走查拍板扩展,管理员班级统计"教师所带班级"
     * 下拉使用)。teacherId 必填,semester 可选精确过滤;仅返回公开 DTO,不暴露 JPA 实体。
     */
    java.util.List<CourseBasicDto> listByTeacher(Long teacherId, String semester);

    /**
     * 批量查课程基本信息(二期验收走查加固,角色 D 学分上限校验使用):
     * 一次取课程名称/学分/学期,避免逐课程 N+1。课程不存在的 id 静默跳过不报错
     * (D 以已选记录的 course_id 调用,记录与课程在无外键约束下理论可短暂不一致)。
     */
    java.util.List<CourseBasicDto> listBasics(java.util.Collection<Long> courseIds);

    /**
     * 按课程集合查排课时段(二期验收走查加固,角色 D 选课时间冲突校验使用)。
     * 返回各课程全部排课行(含各学期),周次已解析为周集合;无排课记录的课程返回空列表,
     * D 对无排课课程放行(拍板口径:仅受学分上限约束,不参与冲突比对)。
     */
    java.util.List<CourseScheduleSlotDto> listScheduleSlots(java.util.Collection<Long> courseIds);

    /**
     * 按学期与场地集合查排课时段(二期验收走查加固,角色 D 选课教室占用冲突校验使用)。
     * 返回该学期这些场地的全部占用行(含占用方课程 id),供 D 排除目标课程自身后判定冲突。
     */
    java.util.List<CourseScheduleSlotDto> listVenueSlots(String semester,
                                                         java.util.Collection<String> venueIds);
}
