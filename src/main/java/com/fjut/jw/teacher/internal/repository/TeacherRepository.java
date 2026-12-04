package com.fjut.jw.teacher.internal.repository;

import com.fjut.jw.teacher.internal.model.Teacher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 教师档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增前校验,数据库 uk_teacher_no 为最终兜底。
 */
public interface TeacherRepository extends JpaRepository<Teacher, Long>, JpaSpecificationExecutor<Teacher> {

    boolean existsByTeacherNo(String teacherNo);
}
