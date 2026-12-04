package com.fjut.jw.student.internal.web.dto;

import java.util.List;

/**
 * 学生批量导入结果(FR-STU-04,契约见分工 B 4.3):
 * 全量校验失败时 successCount=0,errors 定位到行号与列名,未写入任何数据。
 */
public record ImportResultDto(int successCount, int failureCount, List<ImportErrorDto> errors) {
}
