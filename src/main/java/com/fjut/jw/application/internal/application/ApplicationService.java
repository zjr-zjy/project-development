package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.domain.ApplicationStatus;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 申请状态机服务(D-09)。
 * 状态机:待审核 → 通过(副作用同事务立即执行,D-11 接入 Port) / 驳回(原因必填);
 *         待审核 → 已撤回(仅申请人本人)。
 * 通过/驳回/已撤回均为终态,非法再流转返回 7003;
 * 申请不存在或不属于本人统一 7007(口径同 5007,不区分不存在与越权);
 * 审核人身份校验(仅 ADMIN,权限点 APP_REVIEW)在接口层由 D-11 落实,本服务只做状态机与内容校验。
 */
@Service
public class ApplicationService {

    /** 驳回原因长度上限,与 V7007 reject_reason VARCHAR(200) 一致 */
    private static final int REJECT_REASON_MAX = 200;

    private final ApplicationRepository applicationRepository;

    public ApplicationService(ApplicationRepository applicationRepository) {
        this.applicationRepository = applicationRepository;
    }

    /**
     * 审核通过:PENDING → APPROVED,记录审核人与审核时间。
     * 副作用 Port 调用(建课/改排课/占释场地/成绩回退/档案更新)由 D-11 在同一事务内接入;
     * Port 失败整体回滚为待审核并返回 7005,禁止"审核通过但副作用未发生"的悬空态。
     */
    @Transactional
    public Application approve(String appId, String reviewerId) {
        Application application = requireApplication(appId);
        requirePending(application);
        application.setStatus(ApplicationStatus.APPROVED.value());
        application.setReviewerId(reviewerId);
        application.setReviewTime(LocalDateTime.now());
        return application;
    }

    /**
     * 审核驳回:PENDING → REJECTED,原因必填(缺失 7002,超长 9000)并记录审核人与审核时间。
     */
    @Transactional
    public Application reject(String appId, String reviewerId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING, "驳回原因必填");
        }
        if (reason.length() > REJECT_REASON_MAX) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "驳回原因不能超过 200 字");
        }
        Application application = requireApplication(appId);
        requirePending(application);
        application.setStatus(ApplicationStatus.REJECTED.value());
        application.setReviewerId(reviewerId);
        application.setReviewTime(LocalDateTime.now());
        application.setRejectReason(reason);
        return application;
    }

    /**
     * 撤回:PENDING → WITHDRAWN,仅申请人本人(不存在或非本人统一 7007,不泄漏申请存在性)。
     * 撤回后可重新提交新申请;已进入终态的申请不可撤回(7003)。
     */
    @Transactional
    public Application withdraw(String appId, String applicantId) {
        Application application = applicationRepository.findById(appId)
                .filter(app -> app.getApplicantId().equals(applicantId))
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
        requirePending(application);
        application.setStatus(ApplicationStatus.WITHDRAWN.value());
        return application;
    }

    private Application requireApplication(String appId) {
        return applicationRepository.findById(appId)
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_NOT_FOUND));
    }

    private void requirePending(Application application) {
        if (!ApplicationStatus.PENDING.value().equals(application.getStatus())) {
            throw new BusinessException(ErrorCode.APPLICATION_STATUS_NOT_PENDING);
        }
    }
}
