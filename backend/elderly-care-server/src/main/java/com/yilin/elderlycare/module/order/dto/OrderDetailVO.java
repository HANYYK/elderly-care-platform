package com.yilin.elderlycare.module.order.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * 订单详情响应视图对象
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OrderDetailVO extends OrderVO {
    private String serviceDetails;


    private String elderAddress;
    private Long reviewerId;
    private String reviewerName;
    private LocalDateTime reviewedAt;
    private String reviewRemark;
    private String cancelReason;
    private LocalDateTime departTime;
    private LocalDateTime checkInTime;
    private Long travelMinutes;
    private Integer version;
    private List<OrderDispatchVO> dispatches = Collections.emptyList();
}
