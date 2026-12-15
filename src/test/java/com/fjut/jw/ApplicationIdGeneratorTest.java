package com.fjut.jw;

import com.fjut.jw.application.internal.application.ApplicationIdGenerator;
import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.model.Application;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * D-09 申请号生成自测:SQ 规则格式、同类型同日流水递增、当日无记录从 001 起、
 * 跨类型流水独立、跨日期自动归零、app_id 主键重复插入被拒(唯一兜底)。
 */
@SpringBootTest
class ApplicationIdGeneratorTest {

    /** 用远期固定日期造数,避开真实申请数据 */
    private static final LocalDate TEST_DATE = LocalDate.of(2099, 12, 31);

    @Autowired
    private ApplicationIdGenerator idGenerator;

    @Autowired
    private ApplicationRepository applicationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> createdAppIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        applicationRepository.deleteAll();
    }

    @AfterEach
    void tearDown() {
        applicationRepository.deleteAll();
    }

    private Application saveApplication(ApplicationType type, String appId) {
        Application application = new Application();
        application.setAppId(appId);
        application.setType(type.code());
        application.setApplicantId("T0101012020001");
        application.setPayload("{\"reason\":\"测试\"}");
        applicationRepository.save(application);
        createdAppIds.add(appId);
        return application;
    }

    @Test
    void generatesSqRuleFormatAndStartsFrom001WhenEmpty() {
        String appId = idGenerator.nextId(ApplicationType.NEW_COURSE, TEST_DATE);
        assertThat(appId).isEqualTo("SQX991231001");
        assertThat(appId).matches("SQ[XTYCRM]\\d{9}");
    }

    @Test
    void incrementsDailySequencePerType() {
        assertThat(idGenerator.nextId(ApplicationType.NEW_COURSE, TEST_DATE)).isEqualTo("SQX991231001");
        saveApplication(ApplicationType.NEW_COURSE, "SQX991231001");
        assertThat(idGenerator.nextId(ApplicationType.NEW_COURSE, TEST_DATE)).isEqualTo("SQX991231002");

        saveApplication(ApplicationType.NEW_COURSE, "SQX991231002");
        saveApplication(ApplicationType.NEW_COURSE, "SQX991231003");
        assertThat(idGenerator.nextId(ApplicationType.NEW_COURSE, TEST_DATE)).isEqualTo("SQX991231004");
    }

    @Test
    void sequenceIndependentAcrossTypesAndDates() {
        saveApplication(ApplicationType.NEW_COURSE, "SQX991231001");
        saveApplication(ApplicationType.NEW_COURSE, "SQX991231002");

        // 跨类型流水独立:新开课已有 2 单,调停课仍从 001 起
        assertThat(idGenerator.nextId(ApplicationType.RESCHEDULE, TEST_DATE)).isEqualTo("SQT991231001");

        // 跨日期自动归零
        assertThat(idGenerator.nextId(ApplicationType.NEW_COURSE, LocalDate.of(2100, 1, 1)))
                .isEqualTo("SQX000101001");
    }

    @Test
    void duplicateAppIdRejectedByPrimaryKey() {
        saveApplication(ApplicationType.VENUE_BOOKING, "SQY991231001");
        // SQ 号唯一由 app_id 主键兜底:重复申请号插入被拒
        // (String 主键实体的 save() 对已存在 appId 走 merge 不触发 INSERT,故用原生 INSERT 验证约束)
        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO application (app_id, type, applicant_id, payload) VALUES (?, ?, ?, ?)",
                "SQY991231001", "Y", "T0101012020001", "{\"reason\":\"dup\"}"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
