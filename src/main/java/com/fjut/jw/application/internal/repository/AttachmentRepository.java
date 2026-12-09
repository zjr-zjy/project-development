package com.fjut.jw.application.internal.repository;

import com.fjut.jw.application.internal.model.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 申请附件仓库(application 模块内部)。
 * 附件仅 M 类申请允许;上传/下载鉴权由 D-12 落实(本人与管理员)。
 */
public interface AttachmentRepository extends JpaRepository<Attachment, Long> {

    /**
     * 取指定申请的全部附件。
     */
    List<Attachment> findByAppId(String appId);
}
