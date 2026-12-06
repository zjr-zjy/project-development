package com.fjut.jw.grade.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 批量保存成绩请求(FR-GRD-01,任务书 6.2)。
 * 逐条校验 + 单事务提交,任一条不合法整批回滚;每条带 updatedAt 版本,避免覆盖他人修改。
 *
 * @param items 成绩条目,单次不超过 100 条
 */
public record BatchGradeRequest(
        @NotEmpty(message = "成绩条目不能为空")
        @Valid
        List<BatchGradeItem> items) {

    /**
     * 单条成绩条目。
     *
     * @param gradeId   成绩主键(字符串序列化)
     * @param score     百分制成绩;与 status=缺考/缓考 互斥
     * @param status    缺考/缓考 显式标记;已录入由 score 推断,可不传
     * @param updatedAt 最近更新时间,乐观锁版本
     */
    public record BatchGradeItem(
            String gradeId,
            java.math.BigDecimal score,
            String status,
            java.time.LocalDateTime updatedAt) {
    }
}
