package com.fjut.jw.shared.ports;

/**
 * 选课统计查询端口(A-01 建立,签名由角色 D 提供,D-01 冻结)。
 * 用于课程容量校验/重算人数等场景读取选课人数,由 enrollment 模块实现,消费方注入本接口调用。
 */
public interface EnrollmentStatsPort {

    /**
     * 统计课程"已选"状态有效选课人数,已退记录不计入。
     * 供课程模块容量调低校验与"重算人数"(C-04)使用。
     *
     * @param courseId 课程主键
     * @return 有效选课人数,课程无选课时返回 0
     */
    long countActiveByCourse(Long courseId);
}
