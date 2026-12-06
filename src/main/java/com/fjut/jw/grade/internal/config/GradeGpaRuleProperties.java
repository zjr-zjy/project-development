package com.fjut.jw.grade.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 绩点规则配置(角色 E,E-08,任务书 2.3(5))。
 * 默认值与需求报告一致,便于按学校正式规定调整,无需改动代码:
 * <pre>
 * jw:
 *   grade:
 *     gpa-rule:
 *       pass-line: 60      # 及格线,低于该成绩绩点为 0
 *       subtract-base: 50  # 换算基数,绩点 = (成绩 - 基数) ÷ 除数
 *       divide-by: 10
 *       max-point: 4.00    # 绩点上限
 * </pre>
 * 换算结果四舍五入保留两位小数;平均学分绩点 = Σ(绩点×学分) ÷ Σ学分,仅统计参与绩点的课程
 * (已发布且状态为已录入且有分数);缺考/缓考/待录入/未发布不参与。
 */
@Component
@ConfigurationProperties(prefix = "jw.grade.gpa-rule")
public class GradeGpaRuleProperties {

    /** 及格线,成绩低于该值绩点为 0 */
    private BigDecimal passLine = new BigDecimal("60");

    /** 换算基数,绩点 = (成绩 - 基数) ÷ 除数 */
    private BigDecimal subtractBase = new BigDecimal("50");

    /** 换算除数 */
    private BigDecimal divideBy = BigDecimal.TEN;

    /** 绩点上限 */
    private BigDecimal maxPoint = new BigDecimal("4.00");

    public BigDecimal getPassLine() {
        return passLine;
    }

    public void setPassLine(BigDecimal passLine) {
        this.passLine = passLine;
    }

    public BigDecimal getSubtractBase() {
        return subtractBase;
    }

    public void setSubtractBase(BigDecimal subtractBase) {
        this.subtractBase = subtractBase;
    }

    public BigDecimal getDivideBy() {
        return divideBy;
    }

    public void setDivideBy(BigDecimal divideBy) {
        this.divideBy = divideBy;
    }

    public BigDecimal getMaxPoint() {
        return maxPoint;
    }

    public void setMaxPoint(BigDecimal maxPoint) {
        this.maxPoint = maxPoint;
    }
}
