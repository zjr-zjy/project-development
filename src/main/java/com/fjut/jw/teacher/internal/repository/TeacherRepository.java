package com.fjut.jw.teacher.internal.repository;

import com.fjut.jw.teacher.internal.model.Teacher;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 教师档案数据访问。分页组合查询通过 Specification 实现;
 * 唯一性判断供新增前校验,数据库 uk_teacher_no 为最终兜底。
 */
public interface TeacherRepository extends JpaRepository<Teacher, Long>, JpaSpecificationExecutor<Teacher> {

    /** 按工号查教师(C-12 教师课表身份映射),不存在返回 empty */
    java.util.Optional<Teacher> findByTeacherNo(String teacherNo);

    boolean existsByTeacherNo(String teacherNo);
}
