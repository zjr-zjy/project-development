package com.fjut.jw.course.internal.application;

import com.fjut.jw.course.internal.repository.CourseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 名额原子扣减与释放(C-05,角色 C)。
 * 由角色 D 在选课/退课事务内调用,本服务不自建独立事务语义之外的行为:
 * 条件更新由数据库行锁保证并发安全,返回 false 表示容量已满、课程不在开放状态或无可释放名额,
 * 由调用方翻译为对应业务错误码(5002/5003);禁止"先查余量再写入"的竞态写法。
 */
@Service
public class SeatService {

    private final CourseRepository repository;

    public SeatService(CourseRepository repository) {
        this.repository = repository;
    }

    /**
     * 原子占用 1 个名额:status='开放选课' 且 selected_count &lt; capacity 时加 1。
     * 加入调用方事务,选课失败整体回滚时名额一并回滚。
     *
     * @return true 占用成功;false 已满或课程不在开放状态
     */
    @Transactional
    public boolean reserveSeat(Long courseId) {
        return repository.reserveSeat(courseId) == 1;
    }

    /**
     * 释放 1 个名额:selected_count 不低于 0。加入调用方事务,退课失败时随事务回滚。
     *
     * @return true 释放成功;false 无可释放名额
     */
    @Transactional
    public boolean releaseSeat(Long courseId) {
        return repository.releaseSeat(courseId) == 1;
    }
}
