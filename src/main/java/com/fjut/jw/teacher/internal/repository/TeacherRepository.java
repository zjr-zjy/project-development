package com.fjut.jw.teacher.internal.repository;

import com.fjut.jw.teacher.internal.model.Teacher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

/**
 * 教师档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增前校验,数据库 uk_teacher_no 为最终兜底。
 */
public interface TeacherRepository extends JpaRepository<Teacher, Long>, JpaSpecificationExecutor<Teacher> {

    /** 按工号查教师(C-12 教师课表身份映射),不存在返回 empty */
    java.util.Optional<Teacher> findByTeacherNo(String teacherNo);

    boolean existsByTeacherNo(String teacherNo);

    /**
     * 工号生成种子:同前缀(T+学院号+专业号+入职年份)下已用最大流水号。
     * 用 MAX 而非 COUNT:行可能被删除(测试清理等),计数会低估流水导致撞号,取前缀下末 3 位最大值。
     */
    @Query(value = "SELECT COALESCE(MAX(CAST(RIGHT(teacher_no, 3) AS UNSIGNED)), 0) "
            + "FROM teacher WHERE teacher_no LIKE CONCAT(?1, '%')", nativeQuery = true)
    long maxSeqByTeacherNoPrefix(String prefix);
}
