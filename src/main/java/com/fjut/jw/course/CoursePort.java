package com.fjut.jw.course;

import java.math.BigDecimal;

/**
 * 新开课草稿创建公开契约(D-11,信息修改/新开课申请的副作用入口,参照 GradePort 提供方定义惯例)。
 * 由 application 模块(角色 D)在新开课申请审核通过后于同一事务内调用;
 * 实现在 course.internal.CoursePortImpl,复用 CourseService.create 语义(冲突/校验无旁路):
 * 课程号按 K 规则自动生成(K+学院号+性质码+流水号),须指定开课学院;面向专业与学院齐备时
 * 同步生成教学班号;初始状态待开放;course 模块既有校验(学分 0.5~10/教师在职 4004/
 * 学院专业归属 9000)异常直接抛出,申请流程应随异常回滚。
 */
public interface CoursePort {

    /**
     * 创建新开课草稿。
     *
     * @return 课程号与教学班号(审核反馈给申请人)
     */
    CourseDraftResult createDraft(CourseDraftRequest request);

    /** 新开课草稿参数(字段语义与 CourseCreateRequest 对齐) */
    record CourseDraftRequest(
            String semester,
            /** 开课学院主键(K 规则取学院号),必填 */
            Long collegeId,
            /** 面向专业主键,与 collegeId 同时指定时生成教学班号,可空 */
            Long majorId,
            String courseName,
            /** 课程性质文本:必修/限选/任选/实验/公共基础(K 规则映射性质码) */
            String nature,
            Integer hours,
            BigDecimal credits,
            Integer capacity,
            /** 申请人教师主键(任课教师) */
            Long teacherId) {
    }

    /** 创建结果:courseId 为课程(教学班)主键,courseNo 为 K 规则课程号 */
    record CourseDraftResult(Long courseId, String courseNo, String teachingClassNo) {
    }
}
