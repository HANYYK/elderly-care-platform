package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 提交服务预约下单请求体（金额由服务端取服务项目现价，不接收前端传值）
 */
@Data
public class OrderCreateRequest {
    @Pattern(regexp = "[a-zA-Z0-9_-]{8,64}")
    private String requestId;
    private boolean confirmSlotConflict;
    private java.util.Map<String,String> serviceDetails;


    @NotNull(message = "请选择被服务老人")
    private Long elderId;

    @NotNull(message = "请选择服务项目")
    private Long serviceItemId;

    @NotNull(message = "请选择预约日期")
    private LocalDate appointmentDate;

    @NotBlank(message = "请选择预约时段")
    private String appointmentSlot;

    @NotBlank(message = "上门服务地址不能为空")
    @Size(max = 255, message = "上门服务地址长度不能超过255个字符")
    private String serviceAddress;

    @NotBlank(message = "联系电话不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "联系电话必须为11位有效手机号")
    private String contactPhone;

    @Size(max = 500, message = "预约说明长度不能超过500个字符")
    private String remark;
}
