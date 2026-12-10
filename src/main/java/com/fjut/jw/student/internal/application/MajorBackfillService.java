package com.fjut.jw.student.internal.application;

import com.fjut.jw.shared.audit.AuditApi;
import com.fjut.jw.shared.audit.AuditCommand;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 存量学生专业关联回填(B-10):按 major 文本精确匹配专业主数据名称,回填 major_id/college_id;
 * 匹配失败保留 NULL 并输出失败清单(返回值 + 服务日志),不阻断任何流程,满足验收
 * "回填成功率与失败清单输出、有审计"。
 * V7004 迁移内置同口径一次性回填;本服务提供幂等重跑(仅处理 major_id IS NULL 的存量行)
 * 与回填报告。教师 college_id 回填由 V7004 按 department 文本一次性执行,
 * 教师归属以 B-12 教师学院归属 API 为准,不在此重复处理。
 */
@Service
public class MajorBackfillService {

    private static final Logger log = LoggerFactory.getLogger(MajorBackfillService.class);

    private final JdbcTemplate jdbcTemplate;
    private final AuditApi auditApi;

    public MajorBackfillService(JdbcTemplate jdbcTemplate, AuditApi auditApi) {
        this.jdbcTemplate = jdbcTemplate;
        this.auditApi = auditApi;
    }

    /** 回填失败行:学号 + 原专业文本 */
    public record BackfillFailure(String studentNo, String majorText) {
    }

    /** 回填报告:候选数为未关联存量行,matched 为本次成功回填行数,failures 为匹配失败清单 */
    public record BackfillReport(int totalCandidates, int matched, List<BackfillFailure> failures) {
    }

    /**
     * 幂等回填:仅处理 major_id IS NULL 且 major 非空的存量行;
     * 匹配口径与 V7004 迁移完全一致(major.name = student.major 精确相等)。
     */
    @Transactional
    public BackfillReport backfillExisting() {
        Integer candidates = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM student WHERE major_id IS NULL AND major IS NOT NULL", Integer.class);
        int total = candidates == null ? 0 : candidates;
        int matched = jdbcTemplate.update(
                "UPDATE student s JOIN major m ON m.name = s.major "
                        + "SET s.major_id = m.id, s.college_id = m.college_id "
                        + "WHERE s.major_id IS NULL");
        List<BackfillFailure> failures = jdbcTemplate.query(
                "SELECT student_no, major FROM student WHERE major_id IS NULL AND major IS NOT NULL",
                (rs, rowNum) -> new BackfillFailure(rs.getString(1), rs.getString(2)));
        if (!failures.isEmpty()) {
            log.warn("学籍专业关联回填存在 {} 条未匹配存量(保留 NULL):{}", failures.size(),
                    failures.stream().limit(50)
                            .map(f -> f.studentNo() + "(" + f.majorText() + ")")
                            .toList());
        }
        auditApi.record(new AuditCommand(null, "STUDENT_MAJOR_BACKFILL", "STUDENT", null, "SUCCESS",
                "存量专业关联回填:候选 " + total + " 条,回填 " + matched + " 条,失败保留 NULL "
                        + failures.size() + " 条", null));
        return new BackfillReport(total, matched, failures);
    }
}
