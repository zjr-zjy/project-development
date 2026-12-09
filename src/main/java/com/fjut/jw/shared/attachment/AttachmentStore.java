package com.fjut.jw.shared.attachment;

import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 附件存储公共组件(A-13,供 D-12 附件上传下载使用)。
 *
 * 目录规范:基础目录(配置 jw.attachment.base-dir,默认 deploy/uploads)按年月分层
 * {baseDir}/{yyyyMM}/{uuid}.{ext}。
 * 命名:UUID 重命名,不保留用户原始文件名,防止注入与路径探测。
 * 限制:单文件 ≤10MB,仅 pdf/jpg/png/docx。
 * 存储约定:数据库只存 store() 返回的相对路径(attachment.storage_path),
 * 禁止存绝对路径与用户名明文。
 * 下载鉴权约定(业务层由 D-12 实现):附件仅 M 类(个人信息修改)申请支持,
 * 仅申请提交人本人与 ADMIN 审核角色可下载,下载接口必须做归属校验。
 * resolve 对相对路径做白名单校验与归一化,路径越权(穿越/绝对路径/非法格式)一律拒绝。
 */
@Component
public class AttachmentStore {

    /** 单个附件大小上限:10MB。 */
    public static final long MAX_SIZE_BYTES = 10L * 1024 * 1024;
    /** 允许的附件扩展名(小写)。 */
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "jpg", "png", "docx");

    private static final DateTimeFormatter MONTH_DIR = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Pattern STORAGE_PATH_PATTERN =
            Pattern.compile("^\\d{6}/[0-9a-fA-F-]{36}\\.(pdf|jpg|png|docx)$");

    private final Path baseDir;

    public AttachmentStore(@Value("${jw.attachment.base-dir:deploy/uploads}") String baseDir) {
        this.baseDir = Path.of(baseDir).toAbsolutePath().normalize();
    }

    /**
     * 保存上传附件:校验大小与类型,UUID 重命名后按年月落盘。
     * @return 相对存储路径 {yyyyMM}/{uuid}.{ext},数据库按此存 attachment.storage_path
     */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID, "附件为空");
        }
        if (file.getSize() > MAX_SIZE_BYTES) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID,
                    "附件超过 10MB 大小限制");
        }
        String extension = extractExtension(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID,
                    "附件类型不允许,仅支持 pdf/jpg/png/docx");
        }
        String monthDir = LocalDate.now().format(MONTH_DIR);
        String storedName = UUID.randomUUID() + "." + extension;
        try {
            Path dir = baseDir.resolve(monthDir);
            Files.createDirectories(dir);
            Files.copy(file.getInputStream(), dir.resolve(storedName));
        } catch (IOException e) {
            throw new UncheckedIOException("附件写入失败", e);
        }
        return monthDir + "/" + storedName;
    }

    /**
     * 把数据库中的相对存储路径解析为磁盘绝对路径(下载用)。
     * 白名单校验 {yyyyMM}/{uuid}.{ext} 并归一化,路径越权(穿越/绝对路径/非法格式)一律拒绝。
     */
    public Path resolve(String storagePath) {
        if (storagePath == null || !STORAGE_PATH_PATTERN.matcher(storagePath).matches()) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID, "附件路径非法");
        }
        Path resolved = baseDir.resolve(storagePath).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID, "附件路径越权");
        }
        return resolved;
    }

    private String extractExtension(String originalFilename) {
        if (originalFilename == null) {
            return "";
        }
        int dot = originalFilename.lastIndexOf('.');
        if (dot < 0 || dot == originalFilename.length() - 1) {
            return "";
        }
        return originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
