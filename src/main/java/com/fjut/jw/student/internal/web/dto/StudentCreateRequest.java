package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 新增学生请求(FR-STU-01 + 学号自动生成改造)。
 * 新增成功后在同一事务内调用 AccountApi.createLinkedAccount 创建关联账户(用户名=学号)。
 * studentNo 二选一路径由服务层裁决:
 *   ①不传(前端新路径):collegeNo 与 majorNo 必填,学号按 S+学院号(2位)+专业号(4位)+入学年份(4位)+流水(3位) 自动生成;
 *   ②传了(导入/测试造数兼容路径):沿用既有 12 位口径,collegeNo/majorNo 可缺;
 * B-10 起支持学院号/专业号落关联(college_id/major_id),两编号同给或同缺;
 * 提供编号时专业文本以主数据名称为准,导入通道强制提供,手工通道渐进接入(B-12 前端)。
 */
public record StudentCreateRequest(
        @Size(max = 20) String studentNo,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @NotBlank @Size(max = 50) String className,
        @NotBlank @Size(max = 100) String major,
        @NotNull @Min(1900) @Max(2999) Integer gradeYear,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email,
        @NotNull LocalDate enrollDate,
        @Pattern(regexp = "^$|\\d{2}", message = "学院号应为2位数字") String collegeNo,
        @Pattern(regexp = "^$|\\d{4}", message = "专业号应为4位数字") String majorNo) {
}
