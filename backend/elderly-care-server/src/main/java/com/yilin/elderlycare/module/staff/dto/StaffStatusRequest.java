package com.yilin.elderlycare.module.staff.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 修改服务人员在岗状态请求体
 */
@Data
public class StaffStatusRequest {

    @NotBlank(message = "在岗状态不能为空")
    private String serviceStatus;
}
