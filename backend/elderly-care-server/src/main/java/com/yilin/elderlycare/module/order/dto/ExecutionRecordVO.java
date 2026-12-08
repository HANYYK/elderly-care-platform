package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 服务执行记录响应视图对象（动态计算 serviceMinutes，不落库）
 */
@Data
public class ExecutionRecordVO {

    private Long id;
    private Long orderId;
    private Long staffId;
    private String staffName;
    private LocalDateTime checkInTime;
    private LocalDateTime checkOutTime;
    private Long serviceMinutes;
    private String serviceSummary;
    private String abnormalNote;
    private String execStatus;
    private Long confirmedByUserId;
    private String confirmedByName;
    private LocalDateTime confirmedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
