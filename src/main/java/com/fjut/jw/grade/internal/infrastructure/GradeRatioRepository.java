package com.fjut.jw.grade.internal.infrastructure;

import com.fjut.jw.grade.internal.domain.GradeRatio;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 成绩比例仓储(grade 模块内部,E-11)。
 * course_id(课程号)为主键,'DEFAULT' 哨兵行为学校默认模板,由 V7006 初始化兜底。
 */
public interface GradeRatioRepository extends JpaRepository<GradeRatio, String> {
}
