package com.fjut.jw.grade.internal.infrastructure;

import com.fjut.jw.grade.internal.domain.GradeChangeLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 成绩变更留痕仓储(grade 模块内部,角色 E)。
 * 只追加:仅提供插入与查询,不提供更新与删除接口(V6002 口径,保留不少于 180 天)。
 */
public interface GradeChangeLogRepository extends JpaRepository<GradeChangeLog, Long> {

    /** 按成绩主键查询留痕,按操作时间倒序,供修改历史查看(E-06/E-10) */
    List<GradeChangeLog> findByGradeIdOrderByIdDesc(Long gradeId);
}
