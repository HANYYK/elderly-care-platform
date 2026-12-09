package com.yilin.elderlycare.module.order.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 订单超时自动处理与排班清理定时任务配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.schedule")
public class OrderTimeoutProperties {

    private boolean enabled = true;
    private int reviewTimeoutHours = 24;
    private int dispatchTimeoutHours = 2;
    private String reviewTimeoutCron = "0 */10 * * * ?";
    private String dispatchTimeoutCron = "0 */10 * * * ?";
    private String expiredScheduleCron = "0 0 2 * * ?";
}
