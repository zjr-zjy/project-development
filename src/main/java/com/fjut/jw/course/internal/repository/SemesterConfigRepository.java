package com.fjut.jw.course.internal.repository;

import com.fjut.jw.course.internal.model.SemesterConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 学期配置仓库(C-09,course 模块内部):按学期码一对一存取节次时间映射。
 */
public interface SemesterConfigRepository extends JpaRepository<SemesterConfig, Long> {

    Optional<SemesterConfig> findBySemesterCode(String semesterCode);

    boolean existsBySemesterCode(String semesterCode);
}
