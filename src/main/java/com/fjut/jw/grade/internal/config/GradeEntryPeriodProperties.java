package com.fjut.jw.grade.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 成绩录入期全局配置(角色 E,E-05,经管理员确认口径:按学期全局配置,不在 course 表加字段)。
 * 部署时在 application.yml 按学期配置,例如:
 * <pre>
 * jw:
 *   grade:
 *     entry-periods:
 *       "[2026-2027-1]":
 *         start: "2026-01-05 00:00:00"
 *         end: "2026-02-10 23:59:59"
 * </pre>
 * 安全策略(经管理员确认):某学期未配置录入期时按 fail-closed 处理,不允许发布并提示缺少配置;
 * 配置由管理员/运维在部署配置中维护,具体日期开学前补录。
 */
@Component
@ConfigurationProperties(prefix = "jw.grade")
public class GradeEntryPeriodProperties {

    /** 学期 → 录入期起止;时间格式 yyyy-MM-dd HH:mm:ss */
    private Map<String, Period> entryPeriods = new HashMap<>();

    public Map<String, Period> getEntryPeriods() {
        return entryPeriods;
    }

    public void setEntryPeriods(Map<String, Period> entryPeriods) {
        this.entryPeriods = entryPeriods;
    }

    /** 录入期起止(字符串存原始配置,解析失败按未配置的 fail-closed 处理) */
    public static class Period {

        private String start;
        private String end;

        public String getStart() {
            return start;
        }

        public void setStart(String start) {
            this.start = start;
        }

        public String getEnd() {
            return end;
        }

        public void setEnd(String end) {
            this.end = end;
        }
    }
}
