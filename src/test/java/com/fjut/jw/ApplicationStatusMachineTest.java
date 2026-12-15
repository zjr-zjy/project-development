package com.fjut.jw;

import com.fjut.jw.application.internal.application.ApplicationService;
import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.model.Attachment;
import com.fjut.jw.application.internal.model.VenueBooking;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import com.fjut.jw.application.internal.repository.AttachmentRepository;
import com.fjut.jw.application.internal.repository.VenueBookingRepository;
import com.fjut.jw.shared.common.BusinessException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * D-09 申请状态机自测:待审核→通过/驳回(原因必填)/已撤回(仅本人);
 * 终态不可再流转(7003);申请不存在或非本人 7007;驳回原因缺失 7002、超长 9000;
 * V7007 三表迁移落地:attachment/venue_booking 读写对齐,venue_booking 单日 UNIQUE 与节次 CHECK 兜底。
 */
@SpringBootTest
class ApplicationStatusMachineTest {

    private static final String APPLICANT = "T0101012020001";
    private static final String REVIEWER = "A00001";

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private AttachmentRepository attachmentRepository;

    @Autowired
    private VenueBookingRepository venueBookingRepository;

    private final AtomicInteger seq = new AtomicInteger(1);

    @BeforeEach
    void setUp() {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
        seq.set(1);
    }

    @AfterEach
    void tearDown() {
        applicationRepository.deleteAll();
        attachmentRepository.deleteAll();
        venueBookingRepository.deleteAll();
    }

    private Application savePending() {
        // C 类申请:通过时副作用将引用的占用置 CANCELLED(本模块资源,联调最小闭环)
        VenueBooking booking = new VenueBooking();
        booking.setAppId("SQY990101001");
        booking.setVenueId("GJ010101");
        booking.setBookDate(LocalDate.of(2099, 12, 31));
        booking.setStartPeriod(1);
        booking.setEndPeriod(2);
        VenueBooking saved = venueBookingRepository.save(booking);

        Application application = new Application();
        application.setAppId(String.format("SQC990101%03d", seq.getAndIncrement()));
        application.setType(ApplicationType.VENUE_CANCEL.code());
        application.setApplicantId(APPLICANT);
        application.setPayload("{\"bookingId\":" + saved.getBookingId() + "}");
        return applicationRepository.save(application);
    }

    @Test
    void approveTransitionsPendingToApprovedAndRecordsReviewer() {
        Application application = savePending();

        Application approved = applicationService.approve(application.getAppId(), REVIEWER, 999L);

        assertThat(approved.getStatus()).isEqualTo("APPROVED");
        assertThat(approved.getReviewerId()).isEqualTo(REVIEWER);
        assertThat(approved.getReviewTime()).isNotNull();
        assertThat(approved.getRejectReason()).isNull();
        // D-11 副作用同事务落地:C 类通过后引用占用置 CANCELLED
        long bookingId = Long.parseLong(application.getPayload().replaceAll("\\D", ""));
        assertThat(venueBookingRepository.findById(bookingId).orElseThrow().getStatus())
                .isEqualTo("CANCELLED");
    }

    @Test
    void rejectRequiresReasonAndRecordsIt() {
        Application application = savePending();

        assertThatThrownBy(() -> applicationService.reject(application.getAppId(), REVIEWER, "  "))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7002);

        assertThatThrownBy(() -> applicationService.reject(application.getAppId(), REVIEWER, "理".repeat(201)))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(9000);

        Application rejected = applicationService.reject(application.getAppId(), REVIEWER, "原课与排课记录不匹配");
        assertThat(rejected.getStatus()).isEqualTo("REJECTED");
        assertThat(rejected.getRejectReason()).isEqualTo("原课与排课记录不匹配");
        assertThat(rejected.getReviewerId()).isEqualTo(REVIEWER);
        assertThat(rejected.getReviewTime()).isNotNull();
    }

    @Test
    void withdrawOnlyByApplicantAndOnlyPending() {
        Application application = savePending();

        // 非本人撤回:7007,不区分不存在与越权
        assertThatThrownBy(() -> applicationService.withdraw(application.getAppId(), "T0101032099999"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7007);

        Application withdrawn = applicationService.withdraw(application.getAppId(), APPLICANT);
        assertThat(withdrawn.getStatus()).isEqualTo("WITHDRAWN");

        // 已撤回为终态:再次撤回 7003
        assertThatThrownBy(() -> applicationService.withdraw(application.getAppId(), APPLICANT))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7003);
    }

    @Test
    void terminalStatesRejectFurtherTransitions() {
        Application application = savePending();

        applicationService.approve(application.getAppId(), REVIEWER, 999L);

        // 通过为终态:驳回与撤回均 7003
        assertThatThrownBy(() -> applicationService.reject(application.getAppId(), REVIEWER, "再驳回"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7003);
        assertThatThrownBy(() -> applicationService.withdraw(application.getAppId(), APPLICANT))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7003);
    }

    @Test
    void unknownApplicationRejectedWith7007() {
        assertThatThrownBy(() -> applicationService.approve("SQX990101999", REVIEWER, 999L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode().getCode())
                .isEqualTo(7007);
    }

    @Test
    void payloadJsonRoundTripsAndMigrationTablesWritable() {
        Application application = savePending();
        Application loaded = applicationRepository.findById(application.getAppId()).orElseThrow();
        // payload JSON 列按字符串读写往返一致(MySQL 归一化后冒号带空格,先去空格再比对)
        assertThat(loaded.getPayload().replace(" ", "")).contains("\"bookingId\"");

        // attachment 表落地:仅 M 类允许附件的实体对齐
        Attachment attachment = new Attachment();
        attachment.setAppId(application.getAppId());
        attachment.setFileName("证明材料.pdf");
        attachment.setStoragePath("209912/00000000-0000-0000-0000-000000000000.pdf");
        attachmentRepository.save(attachment);
        assertThat(attachmentRepository.findByAppId(application.getAppId())).hasSize(1);

        // venue_booking 表落地:节次 CHECK 与单日 UNIQUE 兜底(venue/date 避开 savePending 所造账本行)
        VenueBooking booking = new VenueBooking();
        booking.setAppId(application.getAppId());
        booking.setVenueId("GJ010102");
        booking.setBookDate(LocalDate.of(2099, 12, 30));
        booking.setStartPeriod(1);
        booking.setEndPeriod(2);
        venueBookingRepository.save(booking);

        assertThatThrownBy(() -> {
            VenueBooking duplicated = new VenueBooking();
            duplicated.setAppId(application.getAppId());
            duplicated.setVenueId("GJ010102");
            duplicated.setBookDate(LocalDate.of(2099, 12, 30));
            duplicated.setStartPeriod(1);
            duplicated.setEndPeriod(3);
            venueBookingRepository.save(duplicated);
            venueBookingRepository.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);

        // 节次越界被 CHECK 拒绝(断言约束名,规避 3819 异常翻译差异)
        assertThatThrownBy(() -> {
            VenueBooking invalid = new VenueBooking();
            invalid.setAppId(application.getAppId());
            invalid.setVenueId("GJ010102");
            invalid.setBookDate(LocalDate.of(2099, 12, 31));
            invalid.setStartPeriod(11);
            invalid.setEndPeriod(12);
            venueBookingRepository.save(invalid);
            venueBookingRepository.flush();
        }).isInstanceOf(RuntimeException.class)
                .hasMessageContaining("ck_venue_booking_period");
    }
}
