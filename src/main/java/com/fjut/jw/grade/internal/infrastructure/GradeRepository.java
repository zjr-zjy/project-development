package com.fjut.jw.grade.internal.infrastructure;

import com.fjut.jw.grade.internal.domain.Grade;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 成绩仓储(grade 模块内部,角色 E)。
 * enrollment_id 唯一约束是幂等初始化与对账补建的最终兜底。
 */
public interface GradeRepository extends JpaRepository<Grade, Long> {

    /** 按选课记录主键查询成绩,一条选课记录至多一条成绩 */
    Optional<Grade> findByEnrollmentId(Long enrollmentId);

    /** 判断选课记录是否已有成绩,事件幂等初始化的快速判定 */
    boolean existsByEnrollmentId(Long enrollmentId);

    /** 批量查询选课记录对应的成绩,对账时避免逐条查询造成 N+1 */
    List<Grade> findByEnrollmentIdIn(Collection<Long> enrollmentIds);

    /** 学生全部成绩记录,本人成绩查询(E-06) */
    List<Grade> findByStudentId(Long studentId);

    /** 课程全部成绩记录,管理员按课程查询(E-06) */
    List<Grade> findByCourseId(Long courseId);

    /** 按状态查询,管理员过滤(E-06) */
    List<Grade> findByStatus(String status);

    /** 判断课程是否存在已发布成绩,比例锁定(6010)的兜底判定(E-11) */
    boolean existsByCourseIdAndPublishedAtIsNotNull(Long courseId);

    /** 课程全部已发布成绩,成绩返回回退(E-13) */
    List<Grade> findByCourseIdAndPublishedAtNotNull(Long courseId);
}
