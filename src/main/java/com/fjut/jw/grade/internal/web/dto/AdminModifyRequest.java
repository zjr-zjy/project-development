package com.fjut.jw.grade.internal.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理员修改已发布成绩请求(FR-GRD-02,E-07)。
 * 必须填写原因(不少于 5 字);携带 updatedAt 版本避免覆盖并发修改;
 * score 与 status=缺考/缓考 互斥,与教师批量保存口径一致。
 *
 * @param score     修改后成绩,可选;与缺考/缓考标记互斥
 * @param status    缺考/缓考显式标记,可选
 * @param updatedAt 修改前读取的更新时间,乐观锁版本
 * @param reason    修改原因,必填且不少于 5 字,写入留痕与审计
 */
public record AdminModifyRequest(
        BigDecimal score,
        String status,
        @NotNull(message = "缺少 updatedAt 版本")
        LocalDateTime updatedAt,
        @NotBlank(message = "修改原因不能为空")
        @Size(min = 5, max = 200, message = "修改原因须为 5~200 字")
        String reason) {
}
