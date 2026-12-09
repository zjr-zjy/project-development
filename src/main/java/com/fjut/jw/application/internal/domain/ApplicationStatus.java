package com.fjut.jw.application.internal.domain;

import java.util.Set;

/**
 * 申请状态(D-09 契约):待审核/通过/驳回/已撤回。
 * 状态机:待审核 → 通过(副作用同事务立即执行) / 驳回(原因必填);
 *         待审核 → 已撤回(仅申请人本人)。
 * 通过/驳回/已撤回均为终态,不可再流转;
 * 状态值与 V7007 的 ENUM('PENDING','APPROVED','REJECTED','WITHDRAWN') 一致,数据库存英文枚举名。
 */
public enum ApplicationStatus {

    PENDING("待审核"),
    APPROVED("通过"),
    REJECTED("驳回"),
    WITHDRAWN("已撤回");

    /** 展示用中文名 */
    private final String label;

    /** 终态集合:到达后不允许任何再流转 */
    public static final Set<ApplicationStatus> TERMINAL = Set.of(APPROVED, REJECTED, WITHDRAWN);

    ApplicationStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 数据库存枚举名 */
    public String value() {
        return name();
    }

    /**
     * 按数据库状态值解析;非字典值返回 null。
     */
    public static ApplicationStatus fromValue(String value) {
        for (ApplicationStatus status : values()) {
            if (status.value().equals(value)) {
                return status;
            }
        }
        return null;
    }
}
