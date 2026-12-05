package com.fjut.jw.grade;

/**
 * 对账结果(E-03)。
 *
 * @param checked 本轮检查的有效选课记录数
 * @param created 本轮补建的待录入成绩数
 * @param failed  本轮未建成且非已存在的记录数(对账整体事务性执行,通常为 0;出现即需人工关注)
 */
public record ReconcileResult(int checked, int created, int failed) {
}
