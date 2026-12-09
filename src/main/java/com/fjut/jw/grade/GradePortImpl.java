package com.fjut.jw.grade;

import com.fjut.jw.grade.internal.domain.Grade;
import com.fjut.jw.grade.internal.domain.GradeChangeLog;
import com.fjut.jw.grade.internal.infrastructure.GradeChangeLogRepository;
import com.fjut.jw.grade.internal.infrastructure.GradeRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * GradePort 实现(E-13,成绩提交返回申请的副作用)。
 * 回退范围:该课程全部已发布成绩(published_at 非空);状态与成绩值保留原样,
 * 仅清空发布标记,教师修改继续走批量保存(乐观锁+归属校验),管理员改已发布仍走 E-07 留痕;
 * 每条回退记录写 grade_change_log(old=新=当前成绩,记录返回事件),operator 为审批管理员;
 * 无已发布成绩时返回 0 且不写日志(重复回退幂等);原因不足 5 字拒绝(PARAM_INVALID)。
 */
@Component
public class GradePortImpl implements GradePort {

    /** 留痕原因最小长度,与 E-07 管理员修改口径一致 */
    private static final int MIN_REASON_LENGTH = 5;

    private final GradeRepository gradeRepository;
    private final GradeChangeLogRepository gradeChangeLogRepository;

    public GradePortImpl(GradeRepository gradeRepository,
                         GradeChangeLogRepository gradeChangeLogRepository) {
        this.gradeRepository = gradeRepository;
        this.gradeChangeLogRepository = gradeChangeLogRepository;
    }

    @Override
    @Transactional
    public int returnToTeacher(Long courseId, String reason, Long operatorId) {
        if (reason == null || reason.trim().length() < MIN_REASON_LENGTH) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "成绩返回原因不得少于 " + MIN_REASON_LENGTH + " 字");
        }
        List<Grade> published = gradeRepository.findByCourseIdAndPublishedAtNotNull(courseId);
        if (published.isEmpty()) {
            return 0;
        }
        for (Grade grade : published) {
            grade.setPublishedAt(null);
            gradeRepository.save(grade);
            GradeChangeLog log = new GradeChangeLog();
            log.setGradeId(grade.getId());
            log.setOldScore(grade.getScore());
            log.setNewScore(grade.getScore());
            log.setReason(reason.trim());
            log.setOperatorId(operatorId);
            gradeChangeLogRepository.save(log);
        }
        return published.size();
    }
}
