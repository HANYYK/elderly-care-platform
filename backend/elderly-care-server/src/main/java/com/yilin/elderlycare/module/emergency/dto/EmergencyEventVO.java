package com.yilin.elderlycare.module.emergency.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 紧急事件展示对象
 */
@Data
@Builder
public class EmergencyEventVO {
    private Integer communityNotified;
    private Integer areaNotified;
    private java.time.LocalDateTime responseDueAt;
    private java.time.LocalDateTime escalatedAt;
    private java.time.LocalDateTime remindedAt;


    private Long id;
    private String eventNo;
    private Long communityId;
    private String communityName;
    private Long elderId;
    private String elderCode;
    private String elderName;
    private String elderPhone;
    private Long reporterUserId;
    private String reporterName;
    private String reporterPhone;
    private String eventType;
    private String eventTypeLabel;
    private String severityLevel;
    private String locationText;
    private String description;
    private String eventStatus;
    private Long handlerUserId;
    private String handlerName;
    private LocalDateTime handledAt;
    private String handleResult;
    private LocalDateTime resolvedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
