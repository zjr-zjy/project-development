package com.fjut.jw.shared.ports;

/**
 * 排课调度端口(C-12,任务书 1.5 对外公开组件):供 application 模块(角色 D)在调停课、
 * 场地预约/撤销申请通过后执行排课副作用;由 course 模块实现(course.internal.SchedulePortImpl),
 * 消费方注入本接口调用;签名冻结于 C-12,供 D-11 副作用接线。
 * 全部方法复用 C-11 三层冲突校验:场地占用 4008/教师时间冲突 4009/周次交叉判定,
 * 周次非法 4010、学期上下文缺失 4012、参数非法 9000 直接抛出,申请流程应随异常回滚。
 */
public interface SchedulePort {

    /**
     * 调停课申请通过:变更既有排课的时间/场地(冲突校验排除自身行)。
     * 排课记录不存在返回 9000。
     */
    void reschedule(Long scheduleId, ScheduleSlotDto slot);

    /**
     * 场地预约申请通过/调课新增占用:为教学班插入排课行(冲突校验后落库),返回新排课主键。
     */
    String occupy(Long courseId, ScheduleSlotDto slot);

    /**
     * 场地撤销申请通过/调停课"纯停课":删除排课行,物理删除。
     */
    void release(Long scheduleId);
}
