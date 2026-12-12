package com.fjut.jw.course.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 新增学期配置请求(C-09):为指定学期维护节次时间映射。
 * semesterCode 须已存在于学期主数据(B-09),缺失返回 4012;重复配置返回 9000;
 * collegeId 可选:空=全局默认配置,非空=该学院覆盖配置(学院须已存在于主数据,缺失 9000;
 * 同一学期码下全局行与各学院行互不冲突,同学院重复返回 9000);
 * sectionTimes 省略时采用默认 10 节(5 大节 x 2 小节)映射(各学院初始状态一致),携带时逐项校验,非法返回 9000。
 */
public record SemesterConfigCreateRequest(
        @NotBlank @Size(max = 20) String semesterCode,
        Long collegeId,
        List<SectionTimeDto> sectionTimes) {
}
