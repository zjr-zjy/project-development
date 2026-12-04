package com.fjut.jw.enrollment;

import com.fjut.jw.shared.ports.EnrollmentStatsPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * EnrollmentStatsPort 实现桩(D-01)。
 * 以条件计数直读 enrollment 表,保证 C-04"重算人数"自 D-01 完成起即可调用;
 * D-03 建立 Repository 后如需可切换为 Repository 统计,签名不变。
 */
@Component
public class EnrollmentStatsPortImpl implements EnrollmentStatsPort {

    private final JdbcTemplate jdbcTemplate;

    public EnrollmentStatsPortImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long countActiveByCourse(Long courseId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM enrollment WHERE course_id = ? AND status = '已选'",
                Long.class,
                courseId);
        return count == null ? 0L : count;
    }
}
