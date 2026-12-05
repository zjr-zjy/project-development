package com.fjut.jw.enrollment.internal.repository;

import com.fjut.jw.enrollment.internal.model.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 选课记录数据访问(D-03)。
 * 唯一键 (student_id, course_id) 由数据库兜底;有效人数统计以 status='已选' 为准。
 */
public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    /**
     * 查询学生某课程的选课记录(含已退,每对学生课程仅一条)。
     */
    Optional<Enrollment> findByStudentIdAndCourseId(Long studentId, Long courseId);

    /**
     * 是否存在指定状态的有效记录。
     */
    boolean existsByStudentIdAndCourseIdAndStatus(Long studentId, Long courseId, String status);

    /**
     * 学生在一批课程内的指定状态记录,用于可选课程列表批量标记"已选"(避免逐条查询造成 N+1)。
     * status 传中文状态值(实体字段为 String,与 V5001 CHECK 约束一致)。
     */
    List<Enrollment> findByStudentIdAndCourseIdInAndStatus(Long studentId,
                                                           Collection<Long> courseIds,
                                                           String status);

    /**
     * 学生本人的指定状态记录,按选课时间倒序("我的选课"数据源)。
     */
    List<Enrollment> findByStudentIdAndStatusOrderByEnrollTimeDesc(Long studentId, String status);

    /**
     * 课程的有效选课记录("已选"),供名单查询与名单导出。
     */
    List<Enrollment> findByCourseIdAndStatusOrderByEnrollTimeAsc(Long courseId, String status);

    /**
     * 课程有效选课人数统计("已选")。
     */
    long countByCourseIdAndStatus(Long courseId, String status);
}
