package com.fjut.jw.application.internal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * 申请附件实体(application 模块内部,不对模块外暴露)。
 * 表结构由 Flyway V7007 管理;仅 M 类(个人信息修改)申请允许附件(应用层校验,D-10 提交时拦截);
 * storage_path 只存 AttachmentStore 返回的相对路径({yyyyMM}/{uuid}.{ext}),下载时经 resolve 防穿越。
 */
@Entity
@Table(name = "attachment")
public class Attachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long fileId;

    /** 所属申请号,引用 application.app_id,应用层保证存在且为 M 类 */
    @Column(name = "app_id", nullable = false, length = 12)
    private String appId;

    /** 用户原始文件名,仅展示用 */
    @Column(name = "file_name", nullable = false, length = 100)
    private String fileName;

    /** 相对存储路径 {yyyyMM}/{uuid}.{ext} */
    @Column(name = "storage_path", nullable = false, length = 200)
    private String storagePath;

    /** 上传时间,由数据库默认值维护 */
    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getFileId() {
        return fileId;
    }

    public String getAppId() {
        return appId;
    }

    public void setAppId(String appId) {
        this.appId = appId;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getStoragePath() {
        return storagePath;
    }

    public void setStoragePath(String storagePath) {
        this.storagePath = storagePath;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
