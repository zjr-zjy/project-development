package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.College;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 学院主数据数据访问。唯一性判断供新增前校验,uk_college_no 为最终兜底。
 */
public interface CollegeRepository extends JpaRepository<College, Long>, JpaSpecificationExecutor<College> {

    boolean existsByCollegeNo(String collegeNo);

    java.util.Optional<College> findByCollegeNo(String collegeNo);
}
