package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 订单分页列表响应视图对象
 */
@Data
public class OrderVO {
    private Integer durationSnapshot;
    private String categorySnapshot;


    private Long id;
    private String orderNo;
    private Long communityId;
    private String communityName;
    private Long elderId;
    private String elderName;
    private String elderPhone;
    private Long requesterUserId;
    private String requesterName;
    private Long serviceItemId;
    private String serviceItemName;
    private String serviceItemCategory;
    private BigDecimal serviceItemPrice;
    private LocalDate appointmentDate;
    private String appointmentSlot;
    private String serviceAddress;
    private String contactPhone;
    private String remark;
    private BigDecimal totalAmount;
    private String orderStatus;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
