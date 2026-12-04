package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 课程状态变更请求(FR-CRS-03/04):开放选课、截止、结课、停用、重新启用。
 * 非法流转返回 4003;非字典值返回 9000;重新开放选课要求任课教师在职,否则 4004。
 */
public record CourseStatusChangeRequest(
        @NotBlank @Size(max = 20) String status) {
}
