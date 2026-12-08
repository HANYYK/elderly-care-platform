package com.yilin.elderlycare.module.system.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 站内通知展示对象
 */
@Data
@Builder
public class NotificationVO {

    private Long id;
    private String notifyType;
    private String notifyTypeLabel;
    private String title;
    private String content;
    private Long bizId;
    private Integer isRead;
    private LocalDateTime readTime;
    private LocalDateTime createTime;
}
