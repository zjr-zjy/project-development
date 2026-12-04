package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 教师停用/恢复请求(FR-TEA-01,B-06)。
 * 重复停用返回 3003;恢复(停用→在职)始终允许,供课程改派后重新开放选课。
 */
public record TeacherStatusChangeRequest(
        @NotBlank @Pattern(regexp = "在职|停用", message = "教师状态取值不合法") String status) {
}
