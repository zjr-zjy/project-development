package com.fjut.jw;

import com.fjut.jw.grade.internal.application.GpaService;
import com.fjut.jw.grade.internal.config.GradeGpaRuleProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * E-08 绩点换算边界单测(纯单元,不起 Spring 上下文):
 * 任务书口径 59.9→0、60→1.0、100→4.0,封顶与四舍五入边界,以及规则配置化覆盖。
 */
class GpaServiceTest {

    private GpaService defaultService() {
        return new GpaService(new GradeGpaRuleProperties());
    }

    @Test
    void boundaries_matchTaskBook() {
        GpaService service = defaultService();
        // 任务书边界:59.9→0、60→1.0、100→4.0
        assertThat(service.toPoint(new BigDecimal("59.9"))).isEqualByComparingTo("0.00");
        assertThat(service.toPoint(new BigDecimal("60"))).isEqualByComparingTo("1.00");
        assertThat(service.toPoint(new BigDecimal("100"))).isEqualByComparingTo("4.00");
        // 常规换算:88.5 → 3.85
        assertThat(service.toPoint(new BigDecimal("88.5"))).isEqualByComparingTo("3.85");
        // 不及格区间:0 → 0.00
        assertThat(service.toPoint(new BigDecimal("0"))).isEqualByComparingTo("0.00");
        assertThat(service.toPoint(new BigDecimal("59.99"))).isEqualByComparingTo("0.00");
        // 封顶:90 → 4.00((90-50)/10=4.0)
        assertThat(service.toPoint(new BigDecimal("90"))).isEqualByComparingTo("4.00");
        // 四舍五入边界:89.95 → 3.995 → 4.00
        assertThat(service.toPoint(new BigDecimal("89.95"))).isEqualByComparingTo("4.00");
        // 89.94 → 3.994 → 3.99
        assertThat(service.toPoint(new BigDecimal("89.94"))).isEqualByComparingTo("3.99");
        // 缺考/缓考无分数:null
        assertThat(service.toPoint(null)).isNull();
    }

    @Test
    void customRule_overridesDefaults() {
        // 学校规则调整示例:及格线 50、基数 40、除数 10、上限 5.00
        GradeGpaRuleProperties custom = new GradeGpaRuleProperties();
        custom.setPassLine(new BigDecimal("50"));
        custom.setSubtractBase(new BigDecimal("40"));
        custom.setDivideBy(BigDecimal.TEN);
        custom.setMaxPoint(new BigDecimal("5.00"));
        GpaService service = new GpaService(custom);

        // 49.9 → 0(低于新及格线)
        assertThat(service.toPoint(new BigDecimal("49.9"))).isEqualByComparingTo("0.00");
        // 55 → (55-40)/10 = 1.50
        assertThat(service.toPoint(new BigDecimal("55"))).isEqualByComparingTo("1.50");
        // 100 → 6.00 → 封顶 5.00
        assertThat(service.toPoint(new BigDecimal("100"))).isEqualByComparingTo("5.00");
    }
}
