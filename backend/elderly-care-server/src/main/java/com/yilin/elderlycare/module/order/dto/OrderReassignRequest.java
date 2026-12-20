package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 人工改派请求体（将待接单订单退回待派单队列）
 */
@Data
public class OrderReassignRequest {

    @Size(max = 255, message = "改派原因不能超过255个字符")
    private String reason;
}
