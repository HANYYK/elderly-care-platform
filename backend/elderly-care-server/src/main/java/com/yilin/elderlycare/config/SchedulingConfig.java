package com.yilin.elderlycare.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Spring 原生定时任务开关配置（不引入 Quartz / XXL-Job，通过 app.schedule.enabled 控制）
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.schedule", name = "enabled", havingValue = "true")
public class SchedulingConfig {
}
