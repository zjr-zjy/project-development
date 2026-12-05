package com.fjut.jw.shared.ports;

/**
 * 成绩状态查询端口(A-01 建立,签名由角色 E 提供,E-02 冻结)。
 * 供选课模块退课校验等场景读取成绩状态,由 grade 模块实现,消费方注入本接口调用。
 *
 * 调用约定(角色 D 退课流程):
 * 已录入、缺考、缓考或已发布的成绩不可退课;端口调用失败时按不可退课处理(fail-closed),
 * 不得默认放行,避免退课后成绩丢失。
 */
public interface GradeStatusPort {

    /**
     * 判断成绩是否已录入或已发布,决定能否退课(D-04 退课校验)。
     * 已录入、缺考、缓考(均由教师显式标记,视为成绩已定)或已发布(published_at 非空)返回 true;
     * 仅"待录入"或无成绩记录返回 false。
     *
     * @param studentId 学生主键
     * @param courseId  课程主键(按学期开课,同一课程编号跨学期为不同 course_id)
     * @return 成绩已定返回 true,可退课返回 false
     */
    boolean hasEnteredOrPublished(Long studentId, Long courseId);

    /**
     * 返回成绩状态,供选课模块提示。
     * 取值为 待录入/已录入/缺考/缓考;成绩已发布(published_at 非空)时统一返回"已发布";
     * 无成绩记录返回 null。
     *
     * @param studentId 学生主键
     * @param courseId  课程主键
     * @return 状态值或 null
     */
    String getStatus(Long studentId, Long courseId);
}
