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

    /** 按专业名称查询(E-16 走查拍板,档案页班级编码反解析用);重名时由调用方取第一条 */
    java.util.List<Major> findByName(String name);

    long countByCollegeId(Long collegeId);
}
