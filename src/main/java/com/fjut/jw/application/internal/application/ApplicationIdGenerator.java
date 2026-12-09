package com.fjut.jw.application.internal.application;

import com.fjut.jw.application.internal.domain.ApplicationType;
import com.fjut.jw.application.internal.repository.ApplicationRepository;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 申请号生成器(D-09):app_id = SQ + 类别码(1位) + 日期(6位yyMMdd) + 当日流水(3位),如 SQX251208001。
 * 流水按"同类型同日最大申请号 +1"生成,当日无记录时从 001 起;
 * 跨类型流水独立,跨日期自动归零。
 * 并发兜底:app_id 为主键,两请求同算同流水时后者插入将违反主键(1062),
 * 由提交方(D-10 的提交 API)捕获冲突后用本生成器重取新流水重试。
 */
@Component
public class ApplicationIdGenerator {

    private static final DateTimeFormatter DATE_PART = DateTimeFormatter.ofPattern("yyMMdd");

    private final ApplicationRepository applicationRepository;

    public ApplicationIdGenerator(ApplicationRepository applicationRepository) {
        this.applicationRepository = applicationRepository;
    }

    /**
     * 生成下一个申请号:SQ + 类别码 + yyMMdd + 3 位流水。
     */
    public String nextId(ApplicationType type, LocalDate date) {
        String prefix = "SQ" + type.code() + date.format(DATE_PART);
        int nextSeq = applicationRepository
                .findTopByTypeAndAppIdStartingWithOrderByAppIdDesc(type.code(), prefix)
                .map(latest -> parseSeq(latest.getAppId()) + 1)
                .orElse(1);
        return prefix + String.format("%03d", nextSeq);
    }

    /**
     * 解析申请号末 3 位流水;格式由 SQ 规则与主键长度约束保证。
     */
    private int parseSeq(String appId) {
        return Integer.parseInt(appId.substring(appId.length() - 3));
    }
}
