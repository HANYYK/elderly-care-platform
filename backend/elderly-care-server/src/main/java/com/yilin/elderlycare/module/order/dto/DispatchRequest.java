package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 确认派单请求体
 */
@Data
public class DispatchRequest {

    @NotNull(message = "请选择指派的服务人员")
    private Long staffId;

    /** 可选排班ID，未传时由服务端按预约日期与时段定位 */
    private Long scheduleId;
}
