package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.domain.ApplicationStatus;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.teacher.TeacherApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 申请状态机与审核编排服务(D-09 状态机 / D-11 副作用接线)。
 * 审核仅管理员(APP_REVIEW 权限,URL 层 + 本服务 requireRole 双重校验):
 * 通过 → 副作用同事务立即执行(失败 7005 整体回滚,申请保持待审核)→ 置 APPROVED;
 * 驳回(原因必填) → REJECTED,不产生任何副作用。
 * 状态机:待审核 → 通过 / 驳回 / 已撤回(仅申请人本人);终态再流转返回 7003;
 * 申请不存在或不属于本人统一 7007(口径同 5007,不区分不存在与越权)。
 */
@Service
public class ApplicationService {

    /** 审核动作字典 */
    public static final String ACTION_APPROVE = "APPROVE";
    public static final String ACTION_REJECT = "REJECT";

    /** 驳回原因长度上限,与 V7007 reject_reason VARCHAR(200) 一致 */
    private static final int REJECT_REASON_MAX = 200;

    private final ApplicationRepository applicationRepository;
    private final ApplicationSideEffects sideEffects;
    private final CurrentUserService currentUserService;
    private final TeacherApi teacherApi;
    private final StudentApi studentApi;

    public ApplicationService(ApplicationRepository applicationRepository,
                              ApplicationSideEffects sideEffects,
                              CurrentUserService currentUserService,
                              TeacherApi teacherApi,
                              StudentApi studentApi) {
        this.applicationRepository = applicationRepository;
        this.sideEffects = sideEffects;
        this.currentUserService = currentUserService;
        this.teacherApi = teacherApi;
        this.studentApi = studentApi;
    }

    /**
     * 审核编排(D-11):仅管理员;action=APPROVE → 副作用同事务执行后置通过,
     * action=REJECT → 驳回(原因必填);其他动作 9000。
     * reviewer_id 记管理员工号(账户 username),operator_id 用管理员账户主键留痕。
     */
    @Transactional
    public Application review(String appId, String action, String reason) {
        CurrentUserDto admin = currentUserService.requireRole(
                com.fjut.jw.shared.security.Role.ADMIN);
        return switch (action == null ? "" : action) {
            case ACTION_APPROVE -> approve(appId, admin.username(), admin.userId());
            case ACTION_REJECT -> reject(appId, admin.username(), reason);
            default -> throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "审核动作非法,须为 APPROVE 或 REJECT: " + action);
        };
    }

    /**
     * 审核通过:PENDING → APPROVED。副作用在同一事务内先执行(D-11),
     * 副作用抛异常时整体回滚为待审核并返回 7005,禁止"审核通过但副作用未发生"的悬空态。
     *
     * @param operatorUserId 审核管理员账户主键(副作用留痕用,如成绩返回 grade_change_log)
     */
    @Transactional
    public Application approve(String appId, String reviewerId, Long operatorUserId) {
        Application application = requireApplication(appId);
        requirePending(application);
        sideEffects.execute(application, operatorUserId);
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
     * 撤回当前登录用户本人的申请:按当前会话解析教师工号/学生学号,
     * 再走 withdraw 的归属与状态校验;管理员无申请入口,按 7007 处理。
     */
    @Transactional
    public Application withdrawCurrent(String appId) {
        CurrentUserDto user = currentUserService.currentUser();
        String applicantNo;
        if (user.role() == Role.TEACHER) {
            applicantNo = teacherApi.getBasic(user.refId()).teacherNo();
        } else if (user.role() == Role.STUDENT) {
            applicantNo = studentApi.getBasic(user.refId()).studentNo();
        } else {
            throw new BusinessException(ErrorCode.APPLICATION_NOT_FOUND);
        }
        return withdraw(appId, applicantNo);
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
