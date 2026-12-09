package com.fjut.jw.grade.internal.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * 批量保存成绩请求(FR-GRD-01,任务书 6.2;E-12 分项扩展)。
 * 逐条校验 + 单事务提交,任一条不合法整批回滚;每条带 updatedAt 版本,避免覆盖他人修改。
 * 条目二选一:单列总分模式(仅 score,一期口径,分项列清空)或分项模式(四分项全提供,
 * 按课程比例加权计算总评并四舍五入取整);缺考/缓考标记与成绩及分项均互斥。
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
     * @param gradeId         成绩主键(字符串序列化)
     * @param score           百分制总评成绩(单列总分模式);与 status=缺考/缓考 及分项互斥
     * @param status          缺考/缓考 显式标记;已录入由 score 或分项推断,可不传
     * @param updatedAt       最近更新时间,乐观锁版本
     * @param homeworkScore   作业分项 0~100,可空(E-12)
     * @param routineScore    平时分项 0~100,可空(E-12)
     * @param experimentScore 实验分项 0~100,仅教师可写(6012),可空(E-12)
     * @param finalScore      期末分项 0~100,可空(E-12)
     */
    public record BatchGradeItem(
            String gradeId,
            java.math.BigDecimal score,
            String status,
            java.time.LocalDateTime updatedAt,
            java.math.BigDecimal homeworkScore,
            java.math.BigDecimal routineScore,
            java.math.BigDecimal experimentScore,
            java.math.BigDecimal finalScore) {

        /** 一期兼容构造器:单列总分模式(分项为空),既有调用方不受影响 */
        public BatchGradeItem(String gradeId, java.math.BigDecimal score, String status,
                              java.time.LocalDateTime updatedAt) {
            this(gradeId, score, status, updatedAt, null, null, null, null);
        }

        /** 任一分项已提供 */
        public boolean hasAnyComponent() {
            return homeworkScore != null || routineScore != null
                    || experimentScore != null || finalScore != null;
        }

        /** 四分项是否全部提供(分项模式要求完整) */
        public boolean hasAllComponents() {
            return homeworkScore != null && routineScore != null
                    && experimentScore != null && finalScore != null;
        }
    }
}
