package com.fjut.jw.student;

import java.util.List;

/**
 * 学生档案公开 API(2026-12-12 管理员拍板扩展:学生可经 M 类申请变更联系方式)。
 * 供 application 模块在学生 M 类申请审核通过后更新学生本人档案;
 * 实现在 student.internal,student 表仅本模块可访问。
 */
public interface StudentProfilePort {

    /**
     * 按白名单字段更新学生本人档案(仅联系方式:phone/email,列宽与 student 表一致)。
     * 字段不在白名单抛 9000,申请流程随异常回滚;返回变更项数。
     */
    int updateProfile(Long studentId, List<StudentFieldChange> changes);

    /** 单项字段变更:field 为白名单字段名,newValue 为变更后取值(文本) */
    record StudentFieldChange(String field, String newValue) {
    }
}
