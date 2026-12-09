package com.fjut.jw.grade.internal.application;

import com.fjut.jw.grade.internal.config.GradeEntryPeriodProperties;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 成绩录入期校验(角色 E,E-05)。
 * 按学期全局配置(经管理员确认口径),发布前校验当前时间处于该学期录入期内;
 * 未配置、配置非法或不在期内均拒绝发布(6008,fail-closed),不得默认放行。
 */
@Component
public class GradeEntryPeriodService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GradeEntryPeriodProperties properties;

    public GradeEntryPeriodService(GradeEntryPeriodProperties properties) {
        this.properties = properties;
    }

    /**
     * 校验当前时间处于指定学期成绩录入期内,否则抛 6008。
     *
     * @param semester 学期,如 2026-2027-1
     */
    public void requireOpen(String semester) {
        GradeEntryPeriodProperties.Period period = properties.getEntryPeriods().get(semester);
        if (period == null || isBlank(period.getStart()) || isBlank(period.getEnd())) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "学期 " + semester + " 成绩录入期未配置,按安全策略不允许发布");
        }
        LocalDateTime start;
        LocalDateTime end;
        try {
            start = LocalDateTime.parse(period.getStart().trim(), FORMATTER);
            end = LocalDateTime.parse(period.getEnd().trim(), FORMATTER);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "学期 " + semester + " 成绩录入期配置格式非法,按安全策略不允许发布");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(start) || now.isAfter(end)) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "当前时间不在学期 " + semester + " 的成绩录入期内(" + period.getStart()
                            + " ~ " + period.getEnd() + "),不允许发布");
        }
    }

    /**
     * 校验当前时间早于指定学期成绩录入期开始(E-11 教师调整比例的窗口口径):
     * 未配置、配置非法或录入期已开始均拒绝(6008,fail-closed,与一期发布口径一致),
     * 教师可联系管理员代设(管理员不受录入期窗口限制)。
     *
     * @param semester 学期,如 2026-2027-1
     */
    public void requireBeforeStart(String semester) {
        GradeEntryPeriodProperties.Period period = properties.getEntryPeriods().get(semester);
        if (period == null || isBlank(period.getStart()) || isBlank(period.getEnd())) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "学期 " + semester + " 成绩录入期未配置,教师比例调整窗口关闭,请联系管理员代设");
        }
        LocalDateTime start;
        try {
            start = LocalDateTime.parse(period.getStart().trim(), FORMATTER);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "学期 " + semester + " 成绩录入期配置格式非法,教师比例调整窗口关闭,请联系管理员代设");
        }
        if (!LocalDateTime.now().isBefore(start)) {
            throw new BusinessException(ErrorCode.GRADE_ENTRY_PERIOD_NOT_OPEN,
                    "学期 " + semester + " 录入期已于 " + period.getStart() + " 开始,教师比例调整窗口已关闭,"
                            + "请联系管理员代设或走成绩提交返回申请");
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
