package com.fjut.jw.application.internal.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.VenueBooking;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.course.CoursePort;
import com.fjut.jw.grade.GradePort;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.ports.SchedulePort;
import com.fjut.jw.shared.ports.ScheduleSlotDto;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.MajorDto;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.student.StudentProfilePort;
import com.fjut.jw.student.StudentRosterDto;
import com.fjut.jw.teacher.ProfilePort;
import com.fjut.jw.teacher.TeacherApi;
import com.fjut.jw.teacher.TeacherOptionDto;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 申请审核通过副作用执行器(D-11):六类申请通过后在审核同一事务内立即执行副作用,
 * 任何失败抛 7005(APPLICATION_SIDE_EFFECT_FAILED)并整体回滚,禁止"审核通过但副作用未发生"的悬空态。
 * 通道:X→CoursePort.createDraft(K 规则建课草稿);T→SchedulePort.reschedule /
 * 纯停课 release(payload.replacement=null);Y→写本模块 venue_booking 占用账本
 * (当日相交占用终检,V7007 拍板口径,不经 SchedulePort.occupy——occupy 语义为排课行,
 * 场地预约无教学班锚点);C→venue_booking 置 CANCELLED(仅原申请人已在提交侧校验);
 * R→GradePort.returnToTeacher(E-13);M→ProfilePort.updateProfile(白名单自改字段)。
 */
@Component
public class ApplicationSideEffects {

    private final CoursePort coursePort;
    private final SchedulePort schedulePort;
    private final GradePort gradePort;
    private final ProfilePort profilePort;
    private final StudentProfilePort studentProfilePort;
    private final TeacherApi teacherApi;
    private final StudentApi studentApi;
    private final MajorApi majorApi;
    private final VenueBookingRepository venueBookingRepository;
    private final ObjectMapper objectMapper;

    public ApplicationSideEffects(CoursePort coursePort,
                                  SchedulePort schedulePort,
                                  GradePort gradePort,
                                  ProfilePort profilePort,
                                  StudentProfilePort studentProfilePort,
                                  TeacherApi teacherApi,
                                  StudentApi studentApi,
                                  MajorApi majorApi,
                                  VenueBookingRepository venueBookingRepository,
                                  ObjectMapper objectMapper) {
        this.coursePort = coursePort;
        this.schedulePort = schedulePort;
        this.gradePort = gradePort;
        this.profilePort = profilePort;
        this.studentProfilePort = studentProfilePort;
        this.teacherApi = teacherApi;
        this.studentApi = studentApi;
        this.majorApi = majorApi;
        this.venueBookingRepository = venueBookingRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * 执行副作用:失败统一包装为 7005,事务由调用方(@Transactional)回滚,
     * 申请保持待审核;副作用成功后再置 APPROVED,顺序保证无悬空态。
     */
    public void execute(Application application, Long operatorUserId) {
        try {
            dispatch(application, operatorUserId);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.APPLICATION_SIDE_EFFECT_FAILED,
                    "副作用执行失败,申请保持待审核: " + e.getMessage());
        }
    }

    private void dispatch(Application application, Long operatorUserId) throws com.fasterxml.jackson.core.JsonProcessingException {
        ApplicationType type = ApplicationType.fromCode(application.getType());
        JsonNode payload = objectMapper.readTree(application.getPayload());
        switch (type) {
            case NEW_COURSE -> createCourseDraft(payload, application.getApplicantId());
            case RESCHEDULE -> reschedule(payload);
            case VENUE_BOOKING -> bookVenue(payload, application.getAppId());
            case VENUE_CANCEL -> cancelBooking(payload);
            case GRADE_RETURN -> gradePort.returnToTeacher(
                    payload.path("teachingClassId").asLong(),
                    payload.path("reason").asText(),
                    operatorUserId);
            case PROFILE_UPDATE -> updateProfile(payload, application.getApplicantId());
        }
    }

    /** X:面向专业与申请人经公开 API 解析主键,K 规则建课草稿 */
    private void createCourseDraft(JsonNode payload, String applicantNo) {
        MajorDto major = requireMajor(payload.path("majors").get(0).asText());
        TeacherOptionDto teacher = requireTeacher(applicantNo);
        coursePort.createDraft(new CoursePort.CourseDraftRequest(
                payload.path("semester").asText(),
                Long.valueOf(major.collegeId()),
                Long.valueOf(major.id()),
                payload.path("courseName").asText(),
                payload.path("natureCode").asText(),
                payload.path("hours").asInt(),
                BigDecimal.valueOf(payload.path("credits").asDouble()),
                payload.path("capacity").asInt(),
                teacher.id()));
    }

    /** T:replacement=null 纯停课删除排课行;否则按新槽变更(冲突校验排除自身行) */
    private void reschedule(JsonNode payload) {
        long scheduleId = payload.path("original").path("scheduleId").asLong();
        JsonNode replacement = payload.path("replacement");
        if (replacement == null || replacement.isNull()) {
            schedulePort.release(scheduleId);
            return;
        }
        schedulePort.reschedule(scheduleId, new ScheduleSlotDto(
                replacement.path("weekday").asInt(),
                replacement.path("startPeriod").asInt(),
                replacement.path("endPeriod").asInt(),
                replacement.path("weeks").asText(),
                replacement.path("venueId").asText()));
    }

    /** Y:当日 ACTIVE 占用与申请区间相交终检后写占用账本 */
    private void bookVenue(JsonNode payload, String appId) {
        String venueId = payload.path("venueId").asText();
        LocalDate bookDate = LocalDate.parse(payload.path("bookDate").asText());
        int start = payload.path("startPeriod").asInt();
        int end = payload.path("endPeriod").asInt();
        for (VenueBooking existing : venueBookingRepository.findByVenueIdAndBookDate(venueId, bookDate)) {
            boolean active = "ACTIVE".equals(existing.getStatus());
            boolean overlap = existing.getStartPeriod() <= end && start <= existing.getEndPeriod();
            if (active && overlap) {
                throw new BusinessException(ErrorCode.PARAM_INVALID,
                        "场地当日占用冲突:" + venueId + " " + bookDate);
            }
        }
        VenueBooking booking = new VenueBooking();
        booking.setAppId(appId);
        booking.setVenueId(venueId);
        booking.setBookDate(bookDate);
        booking.setStartPeriod(start);
        booking.setEndPeriod(end);
        venueBookingRepository.save(booking);
    }

    /** C:占用账本置 CANCELLED(存在性/归属校验已在提交侧完成,终检占用中) */
    private void cancelBooking(JsonNode payload) {
        VenueBooking booking = venueBookingRepository.findById(payload.path("bookingId").asLong())
                .filter(b -> "ACTIVE".equals(b.getStatus()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "场地占用不存在或已撤销,无法撤销"));
        booking.setStatus("CANCELLED");
        venueBookingRepository.save(booking);
    }

    /** M:教师按工号、学生(2026-12-12 拍板扩展,Y/C/M 放开)按学号解析主键后按白名单更新档案 */
    private void updateProfile(JsonNode payload, String applicantNo) {
        java.util.List<ProfilePort.ProfileFieldChange> changes = new java.util.ArrayList<>();
        for (JsonNode item : payload.path("fields")) {
            changes.add(new ProfilePort.ProfileFieldChange(
                    item.path("field").asText(), item.path("newValue").asText()));
        }
        // 教师申请人判定兼容新旧工号口径:6 位 T+学院号(2)+流水(3) 与 14 位自动工号 T+学院号(2)+专业号(4)+年份(4)+流水(3)
        if (applicantNo.matches("T\\d{5}|T\\d{13}")) {
            TeacherOptionDto teacher = requireTeacher(applicantNo);
            profilePort.updateProfile(teacher.id(), changes);
            return;
        }
        StudentRosterDto student = studentApi.getRosterByStudentNo(applicantNo);
        if (student == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "申请学生不存在或已停用: " + applicantNo);
        }
        studentProfilePort.updateProfile(Long.valueOf(student.id()),
                changes.stream()
                        .map(c -> new StudentProfilePort.StudentFieldChange(c.field(), c.newValue()))
                        .toList());
    }

    private MajorDto requireMajor(String majorNo) {
        MajorDto major = majorApi.getByNo(majorNo);
        if (major == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "面向专业不存在: " + majorNo);
        }
        return major;
    }

    private TeacherOptionDto requireTeacher(String teacherNo) {
        TeacherOptionDto teacher = teacherApi.getByTeacherNo(teacherNo);
        if (teacher == null) {
            throw new BusinessException(ErrorCode.PARAM_INVALID,
                    "申请人教师不存在或已停用: " + teacherNo);
        }
        return teacher;
    }
}
