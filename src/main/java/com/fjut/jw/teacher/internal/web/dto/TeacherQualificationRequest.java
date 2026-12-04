package com.fjut.jw.teacher.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 任教资格维护请求(FR-TEA-03,B-06):任教范围或专业方向文本说明,首期不做课程级强校验。
 */
public record TeacherQualificationRequest(
        @NotBlank @Size(max = 200) String qualification) {
}
