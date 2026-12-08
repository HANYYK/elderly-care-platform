package com.yilin.elderlycare.module.order.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 订单分页查询参数
 */
@Data
public class OrderQueryRequest {

    private long pageNum = 1L;
    private long pageSize = 10L;
    private String orderStatus;
    private String keyword;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateFrom;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate dateTo;

    private Long communityId;
}
