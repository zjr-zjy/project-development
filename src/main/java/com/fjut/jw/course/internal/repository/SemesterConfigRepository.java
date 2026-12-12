package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.SemesterConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 学期配置仓库(C-09,course 模块内部):按学期码 + 学院维度存取节次时间映射。
 * college_id 为 NULL 表示全局默认配置(2026-12-12 拍板),同一学期码可另存各行学院覆盖配置。
 */
public interface SemesterConfigRepository extends JpaRepository<SemesterConfig, Long> {

    /** 全局默认配置行(学期码唯一,college_id IS NULL) */
    Optional<SemesterConfig> findBySemesterCodeAndCollegeIdIsNull(String semesterCode);

    /** 指定学院的覆盖配置行 */
    Optional<SemesterConfig> findBySemesterCodeAndCollegeId(String semesterCode, Long collegeId);

    /** 学期的全部配置行(全局 + 各学院),详情回落解析用 */
    List<SemesterConfig> findBySemesterCodeOrderByIdAsc(String semesterCode);

    boolean existsBySemesterCodeAndCollegeIdIsNull(String semesterCode);

    boolean existsBySemesterCodeAndCollegeId(String semesterCode, Long collegeId);
}
