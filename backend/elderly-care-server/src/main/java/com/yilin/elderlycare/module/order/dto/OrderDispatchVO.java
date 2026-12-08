package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单关联派单记录展示视图对象
 */
@Data
public class OrderDispatchVO {

    private Long id;
    private Long orderId;
    private Long staffId;
    private String staffName;
    private Long scheduleId;
    private Long dispatcherUserId;
    private String dispatcherName;
    private BigDecimal recommendScore;
    private String dispatchStatus;
    private LocalDateTime dispatchedAt;
    private LocalDateTime respondedAt;
    private String rejectReason;
}
