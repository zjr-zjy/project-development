package com.fjut.jw.application.internal.application;

import com.fasterxml.jackson.databind.JsonNode;
import com.fjut.jw.application.internal.domain.ApplicationStatus;
import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.application.internal.web.dto.ApplicationSubmittedDto;
import com.fjut.jw.shared.common.BusinessException;
import com.fjut.jw.shared.common.ErrorCode;
import com.fjut.jw.shared.security.CurrentUserDto;
import com.fjut.jw.shared.security.CurrentUserService;
import com.fjut.jw.shared.security.Role;
import com.fjut.jw.student.MajorApi;
import com.fjut.jw.student.StudentApi;
import com.fjut.jw.teacher.TeacherApi;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 六类申请提交服务(D-10)。
 * 申请人仅教师:管理员与学生发起统一 7004(接口层不拦角色,由本服务校验角色保证可达);
 * 类型按 1 位类别码解析,非字典值 7001;payload 为各类型结构化 JSON,按类别 schema 校验,
 * 必填字段缺失或格式非法统一 7002;X 类面向专业经 MajorApi 校验存在;
 * C 类引用的占用账本必须存在、占用中且为本人 Y 类申请所产生(仅原申请人可撤)。
 * 教学班存在性、场地冲突终检等留审核阶段(D-11 SchedulePort/CoursePort 校验),提交只做 schema 校验。
 * 申请号由 ApplicationIdGenerator 生成,并发同流水主键冲突时重取流水重试(最多 3 次)。
 */
@Service
public class ApplicationSubmitService {

    /** 主键冲突重试上限:流水 3 位,同类型同日空间充足,3 次足够覆盖瞬时并发 */
    private static final int ID_CONFLICT_RETRIES = 3;

    private final CurrentUserService currentUserService;
    private final TeacherApi teacherApi;
    private final StudentApi studentApi;
    private final MajorApi majorApi;
    private final ApplicationIdGenerator idGenerator;
    private final VenueBookingRepository venueBookingRepository;
    private final ApplicationRepository applicationRepository;
    private final JdbcTemplate jdbcTemplate;

    public ApplicationSubmitService(CurrentUserService currentUserService,
                                    TeacherApi teacherApi,
                                    StudentApi studentApi,
                                    MajorApi majorApi,
                                    ApplicationIdGenerator idGenerator,
                                    VenueBookingRepository venueBookingRepository,
                                    ApplicationRepository applicationRepository,
                                    JdbcTemplate jdbcTemplate) {
        this.currentUserService = currentUserService;
        this.teacherApi = teacherApi;
        this.studentApi = studentApi;
        this.majorApi = majorApi;
        this.idGenerator = idGenerator;
        this.venueBookingRepository = venueBookingRepository;
        this.applicationRepository = applicationRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 提交申请:type 为 1 位类别码,payload 为对应类型的结构化 JSON。
     * 申请角色校验(2026-12-12 管理员拍板扩展):教师可发起全部六类,学生仅可发起
     * Y 场地预约/C 场地撤销/M 个人信息修改(联系方式字段)三类,管理员无申请——
     * 越权发起统一 7004(接口层不拦角色,由本服务校验角色保证可达);
     * 类型按 1 位类别码解析,非字典值 7001;payload 为各类型结构化 JSON,按类别 schema 校验,
     * 必填字段缺失或格式非法统一 7002;X 类面向专业经 MajorApi 校验存在;
     * C 类引用的占用账本必须存在、占用中且为本人 Y 类申请所产生(仅原申请人可撤)。
     * 教学班存在性、场地冲突终检等留审核阶段(D-11 SchedulePort/CoursePort 校验),提交只做 schema 校验。
     * 写入采用 JdbcTemplate 原生 INSERT(主键冲突在同事务内语句级回滚,捕获后重试不影响事务);
     * 申请号由 ApplicationIdGenerator 生成,并发同流水主键冲突时重取流水重试(最多 3 次)。
     */
    @Transactional
    public ApplicationSubmittedDto submit(String typeCode, JsonNode payload) {
        CurrentUserDto user = currentUserService.currentUser();
        ApplicationType type = ApplicationType.fromCode(typeCode);
        if (type == null) {
            throw new BusinessException(ErrorCode.APPLICATION_TYPE_INVALID);
        }
        // 申请角色校验(2026-12-12 管理员拍板):教师全部六类,学生仅 Y/C/M,管理员无申请,越权 7004
        if (user.role() == Role.ADMIN
                || (user.role() == Role.STUDENT && !STUDENT_ALLOWED.contains(type))) {
            throw new BusinessException(ErrorCode.APPLICATION_APPLICANT_DENIED);
        }
        if (payload == null || payload.isNull() || payload.isMissingNode() || !payload.isObject()) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING, "申请内容 payload 缺失");
        }
        String applicantNo = user.role() == Role.TEACHER
                ? teacherApi.getBasic(user.refId()).teacherNo()
                : studentApi.getBasic(user.refId()).studentNo();
        validatePayload(type, payload, applicantNo, user.role());

        DuplicateKeyException lastConflict = null;
        for (int attempt = 0; attempt < ID_CONFLICT_RETRIES; attempt++) {
            String appId = idGenerator.nextId(type, LocalDate.now());
            try {
                jdbcTemplate.update(
                        "INSERT INTO application (app_id, type, applicant_id, payload, status) VALUES (?, ?, ?, ?, ?)",
                        appId, type.code(), applicantNo, payload.toString(),
                        ApplicationStatus.PENDING.value());
                return new ApplicationSubmittedDto(appId, type.code(), ApplicationStatus.PENDING.value());
            } catch (DuplicateKeyException conflict) {
                lastConflict = conflict;
            }
        }
        throw new BusinessException(ErrorCode.APPLICATION_SIDE_EFFECT_FAILED,
                "申请号生成连续冲突,请重试(" + lastConflict.getMessage() + ")");
    }

    /** 学生可发起的申请类型(2026-12-12 管理员拍板):Y 场地预约/C 场地撤销/M 个人信息修改 */
    private static final java.util.Set<ApplicationType> STUDENT_ALLOWED =
            java.util.Set.of(ApplicationType.VENUE_BOOKING, ApplicationType.VENUE_CANCEL,
                    ApplicationType.PROFILE_UPDATE);

    /** 按类别分发 schema 校验 */
    private void validatePayload(ApplicationType type, JsonNode payload, String applicantNo, Role role) {
        switch (type) {
            case NEW_COURSE -> validateNewCourse(payload);
            case RESCHEDULE -> validateReschedule(payload);
            case VENUE_BOOKING -> validateVenueBooking(payload);
            case VENUE_CANCEL -> validateVenueCancel(payload, applicantNo);
            case GRADE_RETURN -> validateGradeReturn(payload);
            case PROFILE_UPDATE -> validateProfileUpdate(payload, role);
        }
    }

    /** X 类课程性质字典(与 CourseCodeService K 规则映射一致,值为性质文本) */
    private static final java.util.Set<String> NATURE_TEXTS =
            java.util.Set.of("必修", "限选", "任选", "实验", "公共基础");

    /**
     * X 新开课(D-11 联调演进):课程名/课程性质(文本,K 规则映射)/学时/学分/容量
     * /面向专业(恰好一项,K 建课取其学院与专业)/开课学期。
     */
    private void validateNewCourse(JsonNode payload) {
        requireText(payload, "courseName");
        String nature = requireText(payload, "natureCode");
        if (!NATURE_TEXTS.contains(nature)) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                    "课程性质须为 必修/限选/任选/实验/公共基础 之一: " + nature);
        }
        requirePositiveNumber(payload, "hours");
        requirePositiveNumber(payload, "credits");
        requirePositiveLong(payload, "capacity");
        JsonNode majors = payload.get("majors");
        if (majors == null || !majors.isArray() || majors.size() != 1) {
            throw missing("majors");
        }
        String majorNo = requireTextElement(majors.get(0));
        if (majorApi.getByNo(majorNo) == null) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                    "面向专业不存在: " + majorNo);
        }
        requireText(payload, "semester");
    }

    /**
     * T 调停课(D-11 联调演进):教学班 + 原课(scheduleId 定位排课行 + 星期/起始节次/周次)必填;
     * 现课可空(null=纯停课,通过后物理删除排课行),非空时须为完整时间槽
     * (weekday/startPeriod/endPeriod/weeks/venueId,与排课更新参数对齐);理由必填。
     * 原课周次(2026-12-12 拍板):与现课周次同为具体单周,格式校验在审批副作用调 SchedulePort 时统一执行。
     */
    private void validateReschedule(JsonNode payload) {
        requirePositiveLong(payload, "teachingClassId");
        JsonNode original = requireObject(payload, "original");
        requirePositiveLong(original, "scheduleId");
        requireIntRange(original, "weekday", 1, 7);
        requireIntRange(original, "startPeriod", 1, 10);
        requireText(original, "weeks");
        JsonNode replacement = payload.get("replacement");
        if (replacement != null && !replacement.isNull()) {
            if (!replacement.isObject()) {
                throw missing("replacement");
            }
            requireIntRange(replacement, "weekday", 1, 7);
            requireIntRange(replacement, "startPeriod", 1, 10);
            requireIntRange(replacement, "endPeriod", 1, 10);
            requireText(replacement, "weeks");
            requireText(replacement, "venueId");
        }
        requireText(payload, "reason");
    }

    /**
     * Y 场地预约:场地编号/日期(yyyy-MM-dd)/起止节次(1~10 且不倒置)/理由。
     */
    private void validateVenueBooking(JsonNode payload) {
        requireText(payload, "venueId");
        String bookDate = requireText(payload, "bookDate");
        try {
            LocalDate.parse(bookDate);
        } catch (DateTimeParseException e) {
            throw missing("bookDate");
        }
        int start = requireIntRange(payload, "startPeriod", 1, 10);
        int end = requireIntRange(payload, "endPeriod", 1, 10);
        if (start > end) {
            throw missing("endPeriod");
        }
        requireText(payload, "reason");
    }

    /**
     * C 场地撤销:bookingId 必填,引用的占用必须存在、占用中,
     * 且归属于本人提交的 Y 类申请(仅原申请人可撤,管理员不可代撤)。
     */
    private void validateVenueCancel(JsonNode payload, String applicantNo) {
        long bookingId = requirePositiveLong(payload, "bookingId");
        var booking = venueBookingRepository.findById(bookingId)
                .filter(b -> "ACTIVE".equals(b.getStatus()))
                .orElseThrow(() -> new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                        "引用的场地占用不存在或已撤销"));
        String sourceApplicant = applicationRepository.findById(booking.getAppId())
                .map(application -> application.getApplicantId())
                .orElse(null);
        if (!applicantNo.equals(sourceApplicant)) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                    "仅原申请人可撤销场地占用");
        }
    }

    /**
     * R 成绩提交返回:教学班 + 理由(不少于 5 字,与 E-07 管理员修改留痕/E-13 返回留痕同规)。
     */
    private void validateGradeReturn(JsonNode payload) {
        requirePositiveLong(payload, "teachingClassId");
        String reason = requireText(payload, "reason");
        if (reason.length() < 5) {
            throw new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                    "成绩返回理由不少于 5 字");
        }
    }

    /**
     * M 个人信息修改:字段变更数组(每项 field+newValue)+理由;
     * 字段白名单按角色限定(2026-12-12 管理员拍板):学生仅联系方式(phone/email),
     * 教师为联系方式/职称/任教资格(与审核副作用 ProfilePort/StudentProfilePort 落地白名单一致);
     * 提交越白名单 7002,审核副作用还有列宽终检。
     */
    private void validateProfileUpdate(JsonNode payload, Role role) {
        JsonNode fields = payload.get("fields");
        if (fields == null || !fields.isArray() || fields.isEmpty()) {
            throw missing("fields");
        }
        java.util.Set<String> allowed = role == Role.STUDENT
                ? java.util.Set.of("phone", "email")
                : java.util.Set.of("phone", "email", "title", "qualification");
        for (JsonNode item : fields) {
            if (!item.isObject()) {
                throw missing("fields");
            }
            String field = requireText(item, "field");
            if (!allowed.contains(field)) {
                throw missing("fields");
            }
            JsonNode newValue = item.get("newValue");
            if (newValue == null || newValue.isNull()
                    || (newValue.isTextual() && newValue.asText().isBlank())) {
                throw missing("newValue");
            }
        }
        requireText(payload, "reason");
    }

    /** 必填文本字段:缺失/null/非文本/空白统一 7002 */
    private String requireText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual() || value.asText().isBlank()) {
            throw missing(field);
        }
        return value.asText();
    }

    /** 数组元素本身必须是文本(majors 项) */
    private String requireTextElement(JsonNode element) {
        if (element == null || !element.isTextual() || element.asText().isBlank()) {
            throw missing("majors");
        }
        return element.asText();
    }

    /** 必填正整数(teachingClassId/bookingId) */
    private long requirePositiveLong(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.canConvertToLong() || value.asLong() <= 0) {
            throw missing(field);
        }
        return value.asLong();
    }

    /** 必填正数(学时/学分) */
    private double requirePositiveNumber(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isNumber() || value.asDouble() <= 0) {
            throw missing(field);
        }
        return value.asDouble();
    }

    /** 必填整数并限定取值范围(weekday 1~7,节次 1~10) */
    private int requireIntRange(JsonNode node, String field, int min, int max) {
        JsonNode value = node.get(field);
        if (value == null || !value.isInt() || value.asInt() < min || value.asInt() > max) {
            throw missing(field);
        }
        return value.asInt();
    }

    /** 必填对象字段(original) */
    private JsonNode requireObject(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isObject()) {
            throw missing(field);
        }
        return value;
    }

    private BusinessException missing(String field) {
        return new BusinessException(ErrorCode.APPLICATION_CONTENT_MISSING,
                "申请字段缺失或非法: " + field);
    }
}
