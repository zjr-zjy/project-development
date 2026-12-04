package com.fjut.jw.enrollment.internal.repository;

import com.fjut.jw.enrollment.internal.domain.EnrollmentStatus;
import com.fjut.jw.enrollment.internal.model.Enrollment;
import org.springframework.data.jpa.repository.JpaRepository;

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
    boolean existsByStudentIdAndCourseIdAndStatus(Long studentId, Long courseId, EnrollmentStatus status);
}
