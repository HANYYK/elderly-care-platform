package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * 批量生成服务人员排班请求体
 */
@Data
public class StaffScheduleBatchRequest {

    @NotEmpty(message = "请至少选择一名服务人员")
    @Size(max = 100, message = "单次批量排班最多选择 100 名服务人员")
    private List<Long> staffIds;

    @NotNull(message = "开始日期不能为空")
    private LocalDate dateFrom;

    @NotNull(message = "结束日期不能为空")
    private LocalDate dateTo;

    @NotEmpty(message = "请至少选择一个班次时段")
    private List<String> shiftSlots;

    @Min(value = 1, message = "最大接单数不能小于1")
    @Max(value = 20, message = "最大接单数不能超过20")
    private Integer maxOrders = 2;
}
