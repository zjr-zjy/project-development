package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.Course;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 课程数据访问。分页组合查询通过 Specification 实现;
 * "课程编号 + 学期"唯一性判断供新增前校验,数据库 uk_course_no_semester 为最终兜底。
 */
public interface CourseRepository extends JpaRepository<Course, Long>, JpaSpecificationExecutor<Course> {

    boolean existsByCourseNoAndSemester(String courseNo, String semester);
}
