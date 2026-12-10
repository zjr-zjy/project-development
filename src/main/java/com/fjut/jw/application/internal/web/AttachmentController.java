package com.fjut.jw.application.internal.web;

import com.fjut.jw.application.internal.application.AttachmentService;
import com.fjut.jw.application.internal.web.dto.AttachmentDto;
import com.fjut.jw.shared.common.ApiResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 附件接口(FR-APP,角色 D,D-12):仅 M 类(个人信息修改)申请支持附件。
 * 上传仅申请人本人;列表与下载对申请人本人与 ADMIN 审核角色开放(A-13 约定);
 * 大小(10MB)与类型(pdf/jpg/png/docx)校验在 AttachmentStore,违规 7006。
 */
@RestController
public class AttachmentController {

    private final AttachmentService attachmentService;

    public AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    /**
     * 上传附件:multipart 字段 file;非 M 类申请 7006,归属不符 7007。
     */
    @PostMapping("/api/applications/{appId}/attachments")
    public ApiResponse<AttachmentDto> upload(@PathVariable String appId,
                                             @RequestParam("file") MultipartFile file) {
        return ApiResponse.ok(attachmentService.upload(appId, file));
    }

    /**
     * 附件列表:申请人本人或管理员可见。
     */
    @GetMapping("/api/applications/{appId}/attachments")
    public ApiResponse<List<AttachmentDto>> list(@PathVariable String appId) {
        return ApiResponse.ok(attachmentService.list(appId));
    }

    /**
     * 下载附件:Content-Disposition 提供原始文件名(UTF-8 编码)。
     */
    @GetMapping("/api/applications/attachments/{fileId}")
    public ResponseEntity<Resource> download(@PathVariable Long fileId) {
        AttachmentService.DownloadedAttachment downloaded = attachmentService.download(fileId);
        String encodedName = URLEncoder.encode(downloaded.fileName(), StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName)
                .body(new FileSystemResource(downloaded.path()));
    }
}
