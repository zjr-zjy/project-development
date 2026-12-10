package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.web.dto.ApplicationListItemDto;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.teacher.TeacherApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Predicate;

/**
 * 申请查询服务(D-13):申请中心与审核台的数据源。
 * my:仅申请人本人("我的申请",经工号归属过滤);all:仅管理员全量(审核台);
 * 其他角色访问 my 403,非管理员访问 all 403;筛选(状态/类型)在内存分页前过滤,
 * 分页口径与一期一致(page 从 1 开始,size 上限 100)。
 */
@Service
public class ApplicationQueryService {

    private final ApplicationRepository applicationRepository;
    private final CurrentUserService currentUserService;
    private final TeacherApi teacherApi;

    public ApplicationQueryService(ApplicationRepository applicationRepository,
                                   CurrentUserService currentUserService,
                                   TeacherApi teacherApi) {
        this.applicationRepository = applicationRepository;
        this.currentUserService = currentUserService;
        this.teacherApi = teacherApi;
    }

    /**
     * 我的申请:当前教师本人提交的申请,按创建时间倒序;状态/类型可选筛选。
     */
    @Transactional(readOnly = true)
    public PageResult<ApplicationListItemDto> myApplications(String status, String type, int page, int size) {
        CurrentUserDto user = currentUserService.requireRole(Role.TEACHER);
        String teacherNo = teacherApi.getBasic(user.refId()).teacherNo();
        List<Application> mine = applicationRepository.findAll().stream()
                .filter(app -> app.getApplicantId().equals(teacherNo))
                .toList();
        return pageOf(mine, status, type, page, size);
    }

    /**
     * 全量申请(审核台):仅管理员;按创建时间倒序,状态/类型可选筛选。
     */
    @Transactional(readOnly = true)
    public PageResult<ApplicationListItemDto> allApplications(String status, String type, int page, int size) {
        currentUserService.requireRole(Role.ADMIN);
        return pageOf(applicationRepository.findAll(), status, type, page, size);
    }

    private PageResult<ApplicationListItemDto> pageOf(List<Application> all, String status, String type,
                                                      int page, int size) {
        Predicate<Application> byStatus = (status == null || status.isBlank())
                ? app -> true
                : app -> status.equals(app.getStatus());
        Predicate<Application> byType = (type == null || type.isBlank())
                ? app -> true
                : app -> type.equals(app.getType());
        List<ApplicationListItemDto> filtered = all.stream()
                .filter(byStatus)
                .filter(byType)
                .sorted((a, b) -> {
                    int byTime = b.getCreatedAt().compareTo(a.getCreatedAt());
                    return byTime != 0 ? byTime : b.getAppId().compareTo(a.getAppId());
                })
                .map(this::toDto)
                .toList();
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(1, page);
        int fromIndex = Math.min((safePage - 1) * safeSize, filtered.size());
        int toIndex = Math.min(fromIndex + safeSize, filtered.size());
        return new PageResult<>(filtered.subList(fromIndex, toIndex), filtered.size(), safePage, safeSize);
    }

    private ApplicationListItemDto toDto(Application application) {
        return new ApplicationListItemDto(
                application.getAppId(),
                application.getType(),
                application.getApplicantId(),
                application.getPayload(),
                application.getStatus(),
                application.getReviewerId(),
                application.getReviewTime(),
                application.getRejectReason(),
                application.getCreatedAt());
    }
}
