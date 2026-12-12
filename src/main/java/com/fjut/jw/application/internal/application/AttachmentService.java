package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.Attachment;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.application.internal.web.dto.AttachmentDto;
import com.fjut.jw.shared.attachment.AttachmentStore;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.teacher.TeacherApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 附件服务(D-12):仅 M 类(个人信息修改)申请支持附件(V7007 拍板口径)。
 * 上传仅申请人本人(教师/学生均可,管理员无上传入口,归属不符统一 7007;
 * 2026-12-12 拍板扩展:学生可对本人 M 类申请上传附件);
 * 列表与下载对申请人本人与 ADMIN 审核角色开放(A-13 AttachmentStore 鉴权约定);
 * 大小与类型校验由 AttachmentStore 承担(单文件 10MB,仅 pdf/jpg/png/docx,违规 7006)。
 */
@Service
public class AttachmentService {

    private final ApplicationRepository applicationRepository;
    private final AttachmentRepository attachmentRepository;
    private final AttachmentStore attachmentStore;
    private final CurrentUserService currentUserService;
    private final TeacherApi teacherApi;
    private final StudentApi studentApi;

    public AttachmentService(ApplicationRepository applicationRepository,
                             AttachmentRepository attachmentRepository,
                             AttachmentStore attachmentStore,
                             CurrentUserService currentUserService,
                             TeacherApi teacherApi,
                             StudentApi studentApi) {
        this.applicationRepository = applicationRepository;
        this.attachmentRepository = attachmentRepository;
        this.attachmentStore = attachmentStore;
        this.currentUserService = currentUserService;
        this.teacherApi = teacherApi;
        this.studentApi = studentApi;
    }

    /**
     * 上传附件:仅申请人本人对本人 M 类申请上传(教师/学生均可,2026-12-12 拍板扩展);
     * 管理员不可上传,非 M 类申请 7006,归属不符 7007。
     */
    @Transactional
    public AttachmentDto upload(String appId, MultipartFile file) {
        CurrentUserDto user = currentUserService.currentUser();
        if (user.role() == Role.ADMIN) {
            throw new BusinessException(ErrorCode.APPLICATION_NOT_FOUND);
        }
        Application application = applicationRepository.findById(appId)
                .filter(app -> app.getApplicantId().equals(applicantNoOf(user)))
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
        if (ApplicationType.fromCode(application.getType()) != ApplicationType.PROFILE_UPDATE) {
            throw new BusinessException(ErrorCode.APPLICATION_ATTACHMENT_INVALID,
                    "仅个人信息修改申请支持附件");
        }
        String storagePath = attachmentStore.store(file);
        Attachment attachment = new Attachment();
        attachment.setAppId(appId);
        attachment.setFileName(file.getOriginalFilename());
        attachment.setStoragePath(storagePath);
        attachmentRepository.save(attachment);
        return new AttachmentDto(attachment.getFileId(), attachment.getFileName());
    }

    /**
     * 附件列表:申请人本人或 ADMIN 审核角色可见,其余 7007(不泄漏申请存在性)。
     */
    @Transactional(readOnly = true)
    public List<AttachmentDto> list(String appId) {
        requireReadableApplication(appId);
        return attachmentRepository.findByAppId(appId).stream()
                .map(attachment -> new AttachmentDto(attachment.getFileId(), attachment.getFileName()))
                .toList();
    }

    /**
     * 下载:返回磁盘文件与原始文件名;申请人本人或 ADMIN 审核角色可下载,其余 7007。
     */
    @Transactional(readOnly = true)
    public DownloadedAttachment download(Long fileId) {
        Attachment attachment = attachmentRepository.findById(fileId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
        requireReadableApplication(attachment.getAppId());
        return new DownloadedAttachment(
                attachmentStore.resolve(attachment.getStoragePath()),
                attachment.getFileName());
    }

    /** 读权限校验:申请人本人或 ADMIN,其余统一 7007 */
    private void requireReadableApplication(String appId) {
        CurrentUserDto user = currentUserService.currentUser();
        if (user.role() == Role.ADMIN) {
            return;
        }
        applicationRepository.findById(appId)
                .filter(app -> app.getApplicantId().equals(applicantNoOf(user)))
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
    }

    /** 申请人标识:教师取工号,学生取学号(2026-12-12 拍板扩展) */
    private String applicantNoOf(CurrentUserDto user) {
        if (user.role() == Role.TEACHER) {
            return teacherApi.getBasic(user.refId()).teacherNo();
        }
        return studentApi.getBasic(user.refId()).studentNo();
    }

    /** 下载结果:磁盘绝对路径(经 AttachmentStore 白名单解析)与原始文件名 */
    public record DownloadedAttachment(java.nio.file.Path path, String fileName) {
    }
}
