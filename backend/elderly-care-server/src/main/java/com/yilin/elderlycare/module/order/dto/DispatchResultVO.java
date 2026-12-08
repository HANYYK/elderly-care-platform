package com.yilin.elderlycare.module.order.dto;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 派单操作结果响应视图对象
 */
@Data
public class DispatchResultVO {

    private Long dispatchId;
    private Long orderId;
    private Long staffId;
    private String staffName;
    private Long scheduleId;
    private BigDecimal recommendScore;
    private String dispatchStatus;
    private String warning;
}
