package com.fjut.jw.application.internal.domain;

/**
 * 申请类别码(D-09 契约,与 V7007 ck_application_type CHECK 及任务书拍板一致):
 * X 新开课 / T 调停课 / Y 场地预约 / C 场地撤销 / R 成绩提交返回 / M 个人信息修改。
 * app_id 由本类别码参与构成:SQ + 类别码 + 日期(6位) + 当日流水(3位)。
 */
public enum ApplicationType {

    NEW_COURSE("X", "新开课"),
    RESCHEDULE("T", "调停课"),
    VENUE_BOOKING("Y", "场地预约"),
    VENUE_CANCEL("C", "场地撤销"),
    GRADE_RETURN("R", "成绩提交返回"),
    PROFILE_UPDATE("M", "个人信息修改");

    /** app_id 与数据库中使用的 1 位类别码 */
    private final String code;

    /** 展示用中文名 */
    private final String label;

    ApplicationType(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    /**
     * 按 1 位类别码解析;非字典值返回 null。
     */
    public static ApplicationType fromCode(String code) {
        for (ApplicationType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }
}
