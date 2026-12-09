package com.fjut.jw.student.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 学籍状态变更请求(FR-STU-03)。
 * 状态机:在读→休学/退学/毕业/延毕;休学→在读/退学;延毕→在读/退学/毕业;退学、毕业为终态。
 * 延毕为 B-10 二期扩展状态(拍板:延毕生保留原学号,状态单独标记)。
 * reason 可选,记录变更原因供审计与页面展示。
 */
public record StudentStatusChangeRequest(
        @NotBlank @Pattern(regexp = "在读|休学|延毕|退学|毕业", message = "学籍状态取值不合法") String status,
        @Size(max = 200) String reason) {
}
