package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * 新增教师请求(FR-TEA-01,B-12 归属增强 + 工号自动生成改造)。
 * collegeId 必填:新数据强制学院归属(B-10 拍板,NOT NULL 语义由应用层承载);
 * teacherNo 可选,二选一路径由服务层裁决:
 *   ①不传(前端新路径):majorId 与 hireDate 必填,工号按 T+学院号(2位)+专业号(4位)+入职年份(4位)+流水(3位) 自动生成;
 *   ②传了(API/测试造数兼容路径):同样须为 14 位新格式 T+学院号(2位)+专业号(4位)+入职年份(4位)+流水(3位),majorId/hireDate 不强制;
 * department 由服务端按学院名落库,不接收请求值;新增成功后在同一事务内创建关联账户(用户名=工号)。
 */
public record TeacherCreateRequest(
        @Pattern(regexp = "T\\d{13}", message = "工号须为 T+学院号(2位)+专业号(4位)+入职年份(4位)+流水(3位),共 14 位") String teacherNo,
        @NotBlank @Size(max = 50) String name,
        @NotBlank @Pattern(regexp = "[男女]", message = "性别只能是男或女") String gender,
        @Size(max = 50) String title,
        @NotNull(message = "所属学院不能为空") Long collegeId,
        Long majorId,
        LocalDate hireDate,
        @Size(max = 200) String qualification,
        @Pattern(regexp = "^$|1\\d{10}", message = "手机号格式不正确") String phone,
        @Size(max = 100) String email) {
}
