package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 学生档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增/导入前校验,数据库 uk_student_no 为最终兜底。
 */
public interface StudentRepository extends JpaRepository<Student, Long>, JpaSpecificationExecutor<Student> {

    /** 按学号查学生(C-12 学生课表身份映射),不存在返回 empty */
    java.util.Optional<Student> findByStudentNo(String studentNo);

    boolean existsByStudentNo(String studentNo);

    /** 学号生成种子:同前缀(S+学院号+专业号+入学年份)已用流水计数,学生不物理删除,计数即最大流水号 */
    long countByStudentNoStartingWith(String prefix);
}
