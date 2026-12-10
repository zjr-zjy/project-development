package com.fjut.jw.shared.ports;

import java.util.List;

/**
 * 选课查询端口(C-12):按学生查"已选"有效课程的 course 集合,学生课表数据源
 * (任务书拍板数据流:学生=有效选课→教学班→排课)。端口置于 shared.ports 以避免
 * course↔enrollment 模块环依赖(一期 EnrollmentStatsPort 同一先例):course 声明依赖、
 * enrollment 模块实现(EnrollmentQueryPortImpl),消费方注入本接口调用;
 * 签名冻结于 C-12,退课即时生效(仅返回"已选"状态记录)。
 */
public interface EnrollmentQueryPort {

    /**
     * 返回学生"已选"有效课程的 course 主键集合,已退记录不计入;学生无有效选课时返回空集合。
     */
    List<Long> listActiveCourseIds(Long studentId);
}
