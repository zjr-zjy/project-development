package com.fjut.jw.student.internal.web.dto;

import java.time.LocalDate;

/**
 * 学生本人档案(FR-STU 查询,B-08):本人可见完整手机号/邮箱;id 按 LA-01 契约为字符串。
 * classCode(E-16 走查拍板):班级数据中文化后反解析的班级编码(专业号-年级-班序),
 * 供档案页与编码场景并显;班名不符「专业名+年级+序+班」格式或专业名未命中主数据时为 null。
 */
public record StudentMeDto(
        String id,
        String studentNo,
        String name,
        String gender,
        String className,
        String classCode,
        String major,
        Integer gradeYear,
        String phone,
        String email,
        String status,
        LocalDate enrollDate) {
}
