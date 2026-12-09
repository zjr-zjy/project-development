package com.fjut.jw.enrollment;

import com.fjut.jw.shared.ports.EnrollmentQueryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * EnrollmentQueryPort 实现(C-12):按学生查"已选"有效课程的 course 主键集合。
 * 与 EnrollmentStatsPortImpl 同风格以 SQL 直读 enrollment 表,保证 C-12 学生/班级课表
 * 自本节点完成起即可调用;退课(status 变"已退")后即时消失;签名冻结于 C-12,供 D-11 联调。
 */
@Component
public class EnrollmentQueryPortImpl implements EnrollmentQueryPort {

    private final JdbcTemplate jdbcTemplate;

    public EnrollmentQueryPortImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public List<Long> listActiveCourseIds(Long studentId) {
        return jdbcTemplate.queryForList(
                "SELECT course_id FROM enrollment WHERE student_id = ? AND status = '已选'"
                        + " ORDER BY course_id",
                Long.class,
                studentId);
    }
}
