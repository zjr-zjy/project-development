package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.Student;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * 学生档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增/导入前校验,数据库 uk_student_no 为最终兜底。
 */
public interface StudentRepository extends JpaRepository<Student, Long>, JpaSpecificationExecutor<Student> {

    /** 按学号查学生(C-12 学生课表身份映射),不存在返回 empty */
    java.util.Optional<Student> findByStudentNo(String studentNo);

    boolean existsByStudentNo(String studentNo);

    /**
     * 学号生成种子:同前缀(S+学院号+专业号+入学年份)下已用最大流水号。
     * 用 MAX 而非 COUNT:学生可能被删除(导入回滚/测试清理),计数会低估流水导致撞号,取前缀下末 3 位最大值。
     */
    @Query(value = "SELECT COALESCE(MAX(CAST(RIGHT(student_no, 3) AS UNSIGNED)), 0) "
            + "FROM student WHERE student_no LIKE CONCAT(?1, '%')", nativeQuery = true)
    long maxSeqByStudentNoPrefix(String prefix);
}
