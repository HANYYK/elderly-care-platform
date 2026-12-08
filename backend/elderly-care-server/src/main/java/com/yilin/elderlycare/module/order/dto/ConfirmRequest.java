package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户确认服务完成请求体（可空）
 */
@Data
public class ConfirmRequest {

    @Size(max = 255, message = "确认备注长度不能超过255个字符")
    private String remark;
}
