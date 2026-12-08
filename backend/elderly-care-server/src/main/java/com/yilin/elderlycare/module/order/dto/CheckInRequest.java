package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 上门签到请求体（可空，预留备注扩展）
 */
@Data
public class CheckInRequest {

    @Size(max = 255, message = "签到备注长度不能超过255个字符")
    private String remark;
}
