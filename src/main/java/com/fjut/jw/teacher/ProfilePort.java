package com.fjut.jw.teacher;

import java.util.List;

/**
 * 教师档案字段变更公开契约(D-11,个人信息修改申请的副作用入口,参照 GradePort 提供方定义惯例)。
 * 由 application 模块(角色 D)在个人信息修改申请审核通过后于同一事务内调用;
 * 实现在 teacher.internal.ProfilePortImpl,仅允许变更教师本人可自改的白名单字段
 * (phone/email/title/qualification),姓名/院系/状态等敏感字段不可经申请通道变更;
 * 教师不存在或字段非法异常直接抛出,申请流程应随异常回滚。
 */
public interface ProfilePort {

    /**
     * 按白名单字段更新教师本人档案。
     *
     * @param teacherId 教师主键(申请人工号经 TeacherApi.getByTeacherNo 解析)
     * @param changes   字段变更清单(field/newValue),至少一项
     * @return 实际应用的变更条数
     */
    int updateProfile(Long teacherId, List<ProfileFieldChange> changes);

    /** 单项字段变更:field 为白名单字段名,newValue 为变更后取值(文本) */
    record ProfileFieldChange(String field, String newValue) {
    }
}
