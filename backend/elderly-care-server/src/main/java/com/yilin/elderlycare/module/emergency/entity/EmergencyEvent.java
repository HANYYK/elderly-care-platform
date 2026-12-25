package com.yilin.elderlycare.module.emergency.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 紧急事件上报与社区人工处置实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("emergency_event")
public class EmergencyEvent extends BaseEntity {
    private Integer communityNotified;
    private Integer areaNotified;
    private java.time.LocalDateTime responseDueAt;
    private java.time.LocalDateTime escalatedAt;
    private java.time.LocalDateTime remindedAt;
    private String requestId;
    private String requestHash;


    /** 唯一事件编号（EM + yyyyMMddHHmmss + 3位随机） */
    private String eventNo;

    /** 所属社区ID */
    private Long communityId;

    /** 涉事老人档案ID */
    private Long elderId;

    /** 上报人用户ID */
    private Long reporterUserId;

    /** 事件类型：FALL / DISCOMFORT / DEVICE_ALERT / OTHER */
    private String eventType;

    /** 严重程度：LOW / MEDIUM / HIGH */
    private String severityLevel;

    /** 发生地点描述 */
    private String locationText;

    /** 事件情况说明 */
    private String description;

    /** 处理状态：REPORTED / DISPATCHED / PROCESSING / RESOLVED / FALSE_ALARM */
    private String eventStatus;

    /** 受理处置工作人员ID */
    private Long handlerUserId;

    /** 受理时间 */
    private LocalDateTime handledAt;

    /** 社区人工处置过程与结果 */
    private String handleResult;

    /** 结案时间 */
    private LocalDateTime resolvedAt;
}
