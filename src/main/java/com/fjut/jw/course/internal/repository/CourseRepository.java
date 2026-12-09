package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.Course;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 课程数据访问。分页组合查询通过 Specification 实现;
 * "课程编号 + 学期"唯一性判断供新增前校验,数据库 uk_course_no_semester 为最终兜底;
 * reserveSeat/releaseSeat 为单条条件更新,由数据库行锁保证并发不超卖(C-05),
 * selected_count 只允许经这两个方法修改,禁止先查余量再写入。
 */
public interface CourseRepository extends JpaRepository<Course, Long>, JpaSpecificationExecutor<Course> {

    boolean existsByCourseNoAndSemester(String courseNo, String semester);

    /** 指定教师同学期的全部教学班(C-11 教师时间冲突判定行集来源) */
    java.util.List<Course> findByTeacherIdAndSemester(Long teacherId, String semester);

    /**
     * 教学班号序号生成(C-10):统计同学期同学院同专业前缀(含尾分隔符)的已有班数,
     * 序号 = 计数 + 1;课程不物理删除,计数与最大序号等价;唯一键 uk_course_teaching_class_no 为并发兜底。
     */
    long countByTeachingClassNoStartingWith(String prefix);

    /**
     * K 规则课程号流水(C-10):统计同学期同"K+学院号+性质码"前缀的已有课程数,
     * 流水号 = 计数 + 1,按学期重计;课程号跨学期可复用(uk_course_no_semester 含学期)。
     */
    @Query("SELECT COUNT(c) FROM Course c"
            + " WHERE c.courseNo LIKE CONCAT(:prefix, '%') AND c.semester = :semester")
    long countByCourseNoPrefixAndSemester(@Param("prefix") String prefix,
                                          @Param("semester") String semester);

    /**
     * 原子占用 1 个名额:课程必须为开放选课且有余量。
     *
     * @return 影响行数,1 表示占用成功,0 表示已满或课程不在开放状态
     */
    @Modifying
    @Query("UPDATE Course c SET c.selectedCount = c.selectedCount + 1"
            + " WHERE c.id = :id AND c.status = '开放选课' AND c.selectedCount < c.capacity")
    int reserveSeat(@Param("id") Long id);

    /**
     * 释放 1 个名额,selected_count 不低于 0。
     *
     * @return 影响行数,1 表示释放成功,0 表示无可释放名额
     */
    @Modifying
    @Query("UPDATE Course c SET c.selectedCount = c.selectedCount - 1"
            + " WHERE c.id = :id AND c.selectedCount > 0")
    int releaseSeat(@Param("id") Long id);
}
