package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.application.internal.web.dto.ApplicationListItemDto;
import com.fjut.jw.application.internal.web.dto.MyBookingDto;
import com.fjut.jw.shared.common.PageResult;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.teacher.TeacherApi;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.function.Predicate;

/**
 * 申请查询服务(D-13):申请中心与审核台的数据源。
 * my:教师/学生查本人("我的申请",按工号/学号归属过滤,2026-12-12 拍板扩展学生入口);
 * all:仅管理员全量(审核台);管理员访问 my 1005,非管理员访问 all 1005;
 * 筛选(状态/类型)在内存分页前过滤,分页口径与一期一致(page 从 1 开始,size 上限 100)。
 */
@Service
public class ApplicationQueryService {

    private final ApplicationRepository applicationRepository;
    private final VenueBookingRepository venueBookingRepository;
    private final CurrentUserService currentUserService;
    private final TeacherApi teacherApi;
    private final StudentApi studentApi;

    public ApplicationQueryService(ApplicationRepository applicationRepository,
                                   VenueBookingRepository venueBookingRepository,
                                   CurrentUserService currentUserService,
                                   TeacherApi teacherApi,
                                   StudentApi studentApi) {
        this.applicationRepository = applicationRepository;
        this.venueBookingRepository = venueBookingRepository;
        this.currentUserService = currentUserService;
        this.teacherApi = teacherApi;
        this.studentApi = studentApi;
    }

    /**
     * 我的申请:当前教师/学生本人提交的申请(2026-12-12 拍板扩展:学生可发起 Y/C/M),
     * 按创建时间倒序;状态/类型可选筛选;管理员无申请入口(1005)。
     */
    @Transactional(readOnly = true)
    public PageResult<ApplicationListItemDto> myApplications(String status, String type, int page, int size) {
        CurrentUserDto user = currentUserService.currentUser();
        String myNo;
        if (user.role() == Role.TEACHER) {
            myNo = teacherApi.getBasic(user.refId()).teacherNo();
        } else if (user.role() == Role.STUDENT) {
            myNo = studentApi.getBasic(user.refId()).studentNo();
        } else {
            currentUserService.requireRole(Role.TEACHER); // 管理员访问 my 统一 1005
            return null;
        }
        List<Application> mine = applicationRepository.findAll().stream()
                .filter(app -> app.getApplicantId().equals(myNo))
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

    /**
     * 我的场地占用(走查补齐):本人 Y 类申请通过后产生的 ACTIVE 占用,供 C 类撤销下拉选择。
     * 归属口径与 C 类提交侧校验一致(占用.app_id → Y 类申请.applicantId = 本人);
     * 已撤销(CANCELLED)不返回;管理员无申请入口(1005,与 my 口径一致)。
     */
    @Transactional(readOnly = true)
    public List<MyBookingDto> myBookings() {
        CurrentUserDto user = currentUserService.currentUser();
        String myNo;
        if (user.role() == Role.TEACHER) {
            myNo = teacherApi.getBasic(user.refId()).teacherNo();
        } else if (user.role() == Role.STUDENT) {
            myNo = studentApi.getBasic(user.refId()).studentNo();
        } else {
            currentUserService.requireRole(Role.TEACHER); // 管理员访问统一 1005
            return null;
        }
        List<String> myBookingAppIds = applicationRepository
                .findByApplicantIdAndType(myNo, ApplicationType.VENUE_BOOKING.code())
                .stream().map(Application::getAppId).toList();
        if (myBookingAppIds.isEmpty()) {
            return List.of();
        }
        return venueBookingRepository
                .findByAppIdInAndStatusOrderByBookingIdAsc(myBookingAppIds, "ACTIVE")
                .stream()
                .map(booking -> new MyBookingDto(
                        String.valueOf(booking.getBookingId()),
                        booking.getAppId(),
                        booking.getVenueId(),
                        booking.getBookDate().toString(),
                        booking.getStartPeriod(),
                        booking.getEndPeriod()))
                .toList();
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
