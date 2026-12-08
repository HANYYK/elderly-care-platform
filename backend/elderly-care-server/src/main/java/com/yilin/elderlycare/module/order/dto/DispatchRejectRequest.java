package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 服务人员拒单请求体
 */
@Data
public class DispatchRejectRequest {

    @NotBlank(message = "拒单原因不能为空")
    @Size(max = 255, message = "拒单原因长度不能超过255个字符")
    private String rejectReason;
}
