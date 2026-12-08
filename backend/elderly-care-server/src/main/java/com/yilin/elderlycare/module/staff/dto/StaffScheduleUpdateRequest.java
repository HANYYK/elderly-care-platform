package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 修改排班容量与状态请求体（严禁修改 booked_orders 字段）
 */
@Data
public class StaffScheduleUpdateRequest {

    @NotNull(message = "最大接单数不能为空")
    @Min(value = 1, message = "最大接单数不能小于1")
    @Max(value = 20, message = "最大接单数不能超过20")
    private Integer maxOrders;

    @NotBlank(message = "排班状态不能为空")
    private String scheduleStatus;
}
