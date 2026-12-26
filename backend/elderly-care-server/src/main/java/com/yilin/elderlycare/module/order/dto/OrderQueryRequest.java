package com.yilin.elderlycare.module.order.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单分页查询参数
 */
@Data
public class OrderQueryRequest {
    private Long elderId;
    private String planId;
    private String followStatus;
    private List<String> statuses;


    private long pageNum = 1L;
    private long pageSize = 10L;
    private String orderStatus;
    private String keyword;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateTo;

    private Long communityId;

    /** 仅对 DISPATCHER/WORKER 生效：true 时仅返回通过有效派单指派给当前登录服务人员的订单 */
    private Boolean assignedToMe;
}
