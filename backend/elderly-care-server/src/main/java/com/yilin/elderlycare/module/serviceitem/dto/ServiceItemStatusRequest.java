package com.yilin.elderlycare.module.serviceitem.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 服务项目上下架状态变更请求体
 */
@Data
public class ServiceItemStatusRequest {

    @NotNull(message = "上架状态不能为空")
    @Min(value = 0, message = "上架状态取值非法")
    @Max(value = 1, message = "上架状态取值非法")
    private Integer status;
}
