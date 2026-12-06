package com.fjut.jw.grade.internal.application;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 绩点换算(角色 E)。
 * 规则(经管理员确认,与需求报告一致,后续如学校正式规定不同可再调整):
 * 成绩 < 60 绩点为 0;60 及以上为 (成绩 - 50) / 10,上限 4.0;缺考/缓考/待录入不参与绩点(不调用本方法)。
 * 边界:59.9 → 0.00、60 → 1.00、88.5 → 3.85、100 → 4.00(5.0 封顶)。
 */
@Component
public class GpaService {

    private static final BigDecimal PASS_LINE = new BigDecimal("60");
    private static final BigDecimal SUBTRACT_BASE = new BigDecimal("50");
    private static final BigDecimal DIVISOR = BigDecimal.TEN;
    private static final BigDecimal CAP = new BigDecimal("4.00");
    private static final BigDecimal ZERO_POINT = new BigDecimal("0.00");

    /**
     * 百分制成绩换算绩点,保留两位小数。
     *
     * @param score 百分制成绩,调用方保证非空且 0~100
     * @return 绩点 0.00~4.00
     */
    public BigDecimal toPoint(BigDecimal score) {
        if (score == null) {
            return null;
        }
        if (score.compareTo(PASS_LINE) < 0) {
            return ZERO_POINT;
        }
        BigDecimal point = score.subtract(SUBTRACT_BASE)
                .divide(DIVISOR, 2, RoundingMode.HALF_UP);
        return point.compareTo(CAP) > 0 ? CAP : point;
    }
}
