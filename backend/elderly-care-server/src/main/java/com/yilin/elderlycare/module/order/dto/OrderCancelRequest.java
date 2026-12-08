package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 取消服务订单请求体
 */
@Data
public class OrderCancelRequest {

    @NotBlank(message = "取消原因不能为空")
    @Size(max = 255, message = "取消原因长度不能超过255个字符")
    private String cancelReason;
}
