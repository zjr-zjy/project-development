package com.fjut.jw;

import com.fjut.jw.shared.ports.GradeStatusPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E-02 GradeStatusPort 自测:无记录、待录入、已录入、缺考、缓考、已发布(含缺考已发布)
 * 的退课判定与状态提示,供角色 D 退课校验(fail-closed)联调。
 * 测试数据使用 910000+ 的测试专用 enrollment_id 段,清理互不影响。
 */
@SpringBootTest
class GradeStatusPortTest {

    /** 测试专用 enrollment_id 下限,清理按该段执行 */
    private static final long TEST_ENROLLMENT_ID_BASE = 910000L;

    @Autowired
    private GradeStatusPort gradeStatusPort;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanup() {
        jdbcTemplate.update("DELETE FROM grade WHERE enrollment_id >= ?", TEST_ENROLLMENT_ID_BASE);
    }

    @Test
    void noGradeRecord_returnsFalseAndNull() {
        assertThat(gradeStatusPort.hasEnteredOrPublished(910001L, 910002L)).isFalse();
        assertThat(gradeStatusPort.getStatus(910001L, 910002L)).isNull();
    }

    @Test
    void pendingEntry_canDrop() {
        insertGrade(910011L, 910001L, 910002L, null, "待录入", null);

        assertThat(gradeStatusPort.hasEnteredOrPublished(910001L, 910002L)).isFalse();
        assertThat(gradeStatusPort.getStatus(910001L, 910002L)).isEqualTo("待录入");
    }

    @Test
    void enteredScore_cannotDrop() {
        insertGrade(910012L, 910003L, 910004L, new BigDecimal("88.5"), "已录入", null);

        assertThat(gradeStatusPort.hasEnteredOrPublished(910003L, 910004L)).isTrue();
        assertThat(gradeStatusPort.getStatus(910003L, 910004L)).isEqualTo("已录入");
    }

    @Test
    void absentAndDeferred_areEnteredStates_cannotDrop() {
        // 缺考/缓考由教师显式标记,视为成绩已定,不可退课
        insertGrade(910013L, 910005L, 910006L, null, "缺考", null);
        insertGrade(910014L, 910007L, 910008L, null, "缓考", null);

        assertThat(gradeStatusPort.hasEnteredOrPublished(910005L, 910006L)).isTrue();
        assertThat(gradeStatusPort.getStatus(910005L, 910006L)).isEqualTo("缺考");
        assertThat(gradeStatusPort.hasEnteredOrPublished(910007L, 910008L)).isTrue();
        assertThat(gradeStatusPort.getStatus(910007L, 910008L)).isEqualTo("缓考");
    }

    @Test
    void published_reportsPublished_evenIfAbsentMarked() {
        insertGrade(910015L, 910009L, 910010L, new BigDecimal("92.0"), "已录入", LocalDateTime.now());
        insertGrade(910016L, 910011L, 910012L, null, "缺考", LocalDateTime.now());

        assertThat(gradeStatusPort.hasEnteredOrPublished(910009L, 910010L)).isTrue();
        assertThat(gradeStatusPort.getStatus(910009L, 910010L)).isEqualTo("已发布");
        assertThat(gradeStatusPort.hasEnteredOrPublished(910011L, 910012L)).isTrue();
        assertThat(gradeStatusPort.getStatus(910011L, 910012L)).isEqualTo("已发布");
    }

    private void insertGrade(long enrollmentId, long studentId, long courseId,
                             BigDecimal score, String status, LocalDateTime publishedAt) {
        jdbcTemplate.update(
                "INSERT INTO grade (enrollment_id, student_id, course_id, score, status, published_at)"
                        + " VALUES (?, ?, ?, ?, ?, ?)",
                enrollmentId, studentId, courseId, score, status,
                publishedAt == null ? null : Timestamp.valueOf(publishedAt));
    }
}
