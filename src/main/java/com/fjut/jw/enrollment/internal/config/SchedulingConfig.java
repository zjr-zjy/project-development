package com.fjut.jw.enrollment.internal.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 选课模块调度配置(D-06):启用事件补投与每日对账定时任务。
 * 仅本模块配置,不动工程主类。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
