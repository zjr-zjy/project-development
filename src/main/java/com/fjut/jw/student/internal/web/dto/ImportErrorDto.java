package com.fjut.jw.student.internal.web.dto;

/**
 * 导入错误行(LB-02):row 为 Excel 行号(含表头,数据自第 2 行起),column 为列名。
 */
public record ImportErrorDto(int row, String column, String message) {
}
