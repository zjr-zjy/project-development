package com.fjut.jw.grade;

/**
 * 成绩返回公开契约(E-13,信息修改/成绩提交返回申请的副作用入口,由申请审批模块经审批通过后调用)。
 * 接口按提供方定义惯例置于 grade 包根(与 StudentApi/CourseApi 同模式);D-11 联调时
 * 申请副作用经本端口触发,不直接依赖 grade 内部实现。
 *
 * 回退口径:发布以 published_at 标记、状态保留原值(GradeStatusPortImpl 一期口径),
 * 返回即清空 published_at,成绩值与状态原样保留,教师可在其上继续修改后重新发布;
 * 回退动作写入 grade_change_log 留痕(原因与操作人来自审批上下文),不绕过既有留痕链路。
 */
public interface GradePort {

    /**
     * 成绩返回:将指定课程全部已发布成绩回退为录入态(published_at 清空,status/score 保留)。
     *
     * @param courseId   课程(教学班)主键
     * @param reason     返回原因,不少于 5 字(与 E-07 管理员修改留痕同规)
     * @param operatorId 审批管理员账户主键(留痕 operator_id)
     * @return 回退的成绩条数;0 表示该课程无已发布成绩(重复调用幂等)
     */
    int returnToTeacher(Long courseId, String reason, Long operatorId);
}
