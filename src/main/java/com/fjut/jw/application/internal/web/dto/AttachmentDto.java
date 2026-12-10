package com.fjut.jw.application.internal.web.dto;

/**
 * 附件条目(D-12):storage_path 为内部相对存储路径,不对模块外返回;
 * 下载凭 fileId 走下载端点,原始文件名仅展示用。
 */
public record AttachmentDto(
        Long fileId,
        String fileName
) {
}
