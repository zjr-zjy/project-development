package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增学期配置请求(C-09):为指定学期维护节次时间映射。
 * semesterCode 须已存在于学期主数据(B-09),缺失返回 4012;重复配置返回 9000;
 * sectionTimes 省略时采用默认 10 节(5 大节 x 2 小节)映射,携带时逐项校验,非法返回 9000。
 */
public record SemesterConfigCreateRequest(
        @NotBlank @Size(max = 20) String semesterCode,
        List<SectionTimeDto> sectionTimes) {
}
