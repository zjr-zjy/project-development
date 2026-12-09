package com.fjut.jw.student.internal.repository;

import com.fjut.jw.student.internal.model.Major;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * 专业主数据数据访问。唯一性判断供新增前校验,uk_major_no/uk_major_moe_code 为最终兜底。
 */
public interface MajorRepository extends JpaRepository<Major, Long>, JpaSpecificationExecutor<Major> {

    boolean existsByMajorNo(String majorNo);

    boolean existsByMoeCode(String moeCode);

    java.util.Optional<Major> findByMajorNo(String majorNo);

    java.util.Optional<Major> findByMoeCode(String moeCode);

    java.util.List<Major> findByCollegeId(Long collegeId);

    long countByCollegeId(Long collegeId);
}
