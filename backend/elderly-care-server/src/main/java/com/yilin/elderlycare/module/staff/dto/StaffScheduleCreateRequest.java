package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;

/**
 * 单条新增服务人员排班请求体
 */
@Data
public class StaffScheduleCreateRequest {

    @NotNull(message = "请选择服务人员")
    private Long staffId;

    @NotNull(message = "请选择排班日期")
    private LocalDate workDate;

    @NotBlank(message = "请选择班次时段")
    private String shiftSlot;

    @Min(value = 1, message = "最大接单数不能小于1")
    @Max(value = 20, message = "最大接单数不能超过20")
    private Integer maxOrders = 2;
}
