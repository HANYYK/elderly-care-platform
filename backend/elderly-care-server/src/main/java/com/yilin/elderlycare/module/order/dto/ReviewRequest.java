package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 订单审核请求体
 */
@Data
public class ReviewRequest {

    @NotNull(message = "请明确审核是否通过")
    private Boolean reviewPass;

    @Size(max = 255, message = "审核意见长度不能超过255个字符")
    private String reviewRemark;
}
