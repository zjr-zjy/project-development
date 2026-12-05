package com.fjut.jw.grade;

import com.fjut.jw.shared.ports.GradeStatusPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * GradeStatusPort 实现(E-02)。
 * 按 (student_id, course_id) 直读 grade 表取最新一条成绩记录:
 * course_id 为按学期开课的独立主键(uk_course_no_semester),同一学生同一课程同一学期
 * 最多一条有效选课与一条成绩(uk_enrollment_student_course、uk_grade_enrollment 兜底),
 * 历史学期重修课程的 course_id 不同,互不影响;多行时取最新一条做防御。
 * E-03 建立 GradeRepository 后如需可切换为 Repository 实现,签名不变。
 * 查询异常向上抛出,由调用方(角色 D 退课)按 fail-closed 拒绝退课。
 * 发布口径(经管理员确认):发布以 published_at 标记,状态保留原值;对外提示统一表现为"已发布"。
 */
@Component
public class GradeStatusPortImpl implements GradeStatusPort {

    /** 待录入状态值,与 V6001 ck_grade_status CHECK 约束一致 */
    private static final String STATUS_PENDING = "待录入";

    /** 已发布对外状态值,契约口径:getStatus 对已发布成绩统一返回该值 */
    private static final String STATUS_PUBLISHED_VIEW = "已发布";

    private static final String LATEST_GRADE_SQL =
            "SELECT status, published_at FROM grade"
                    + " WHERE student_id = ? AND course_id = ? ORDER BY id DESC LIMIT 1";

    private final JdbcTemplate jdbcTemplate;

    public GradeStatusPortImpl(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean hasEnteredOrPublished(Long studentId, Long courseId) {
        Map<String, Object> row = findLatest(studentId, courseId);
        if (row == null) {
            return false;
        }
        // 已录入/缺考/缓考均为教师显式标记的成绩已定状态;缺考/缓考虽无分数同样不可退课
        return !STATUS_PENDING.equals(row.get("status")) || row.get("published_at") != null;
    }

    @Override
    public String getStatus(Long studentId, Long courseId) {
        Map<String, Object> row = findLatest(studentId, courseId);
        if (row == null) {
            return null;
        }
        return row.get("published_at") != null ? STATUS_PUBLISHED_VIEW : (String) row.get("status");
    }

    /** 查询最新成绩行,无记录返回 null */
    private Map<String, Object> findLatest(Long studentId, Long courseId) {
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(LATEST_GRADE_SQL, studentId, courseId);
        return rows.isEmpty() ? null : rows.get(0);
    }
}
