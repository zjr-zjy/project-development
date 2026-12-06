package com.fjut.jw.grade.internal.application;

import com.fjut.jw.grade.internal.config.GradeGpaRuleProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 绩点换算(角色 E,E-08 配置化)。
 * 规则(默认值与需求报告一致,经 jw.grade.gpa-rule 配置项可调整,便于按学校正式规定变更):
 * 成绩 < 及格线(默认 60)绩点为 0;及格线及以上为 (成绩 - 基数) ÷ 除数,上限 4.0;
 * 缺考/缓考/待录入不参与绩点(不调用本方法)。
 * 边界:59.9 → 0.00、60 → 1.00、88.5 → 3.85、100 → 4.00(封顶)。
 */
@Component
public class GpaService {

    private final GradeGpaRuleProperties rule;

    public GpaService(GradeGpaRuleProperties rule) {
        this.rule = rule;
    }

    /**
     * 百分制成绩换算绩点,保留两位小数,四舍五入(HALF_UP)。
     *
     * @param score 百分制成绩,调用方保证非空且 0~100
     * @return 绩点 0 ~ 上限(默认 4.00)
     */
    public BigDecimal toPoint(BigDecimal score) {
        if (score == null) {
            return null;
        }
        if (score.compareTo(rule.getPassLine()) < 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal point = score.subtract(rule.getSubtractBase())
                .divide(rule.getDivideBy(), 2, RoundingMode.HALF_UP);
        return point.compareTo(rule.getMaxPoint()) > 0 ? rule.getMaxPoint() : point;
    }
}
