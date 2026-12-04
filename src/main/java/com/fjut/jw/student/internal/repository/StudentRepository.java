package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 学生档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增/导入前校验,数据库 uk_student_no 为最终兜底。
 */
public interface StudentRepository extends JpaRepository<Student, Long>, JpaSpecificationExecutor<Student> {

    boolean existsByStudentNo(String studentNo);
}
