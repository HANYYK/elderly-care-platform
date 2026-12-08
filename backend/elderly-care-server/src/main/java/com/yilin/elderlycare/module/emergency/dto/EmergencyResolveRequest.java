package com.yilin.elderlycare.module.emergency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 紧急事件结案请求体
 */
@Data
public class EmergencyResolveRequest {

    /** 结案状态：RESOLVED（已处置结案）或 FALSE_ALARM（误报） */
    @NotBlank(message = "结案状态不能为空")
    private String resultStatus;

    /** 社区人工处置过程与结果说明（必填，不少于10个字符） */
    @NotBlank(message = "处置结果说明不能为空")
    @Size(min = 10, max = 500, message = "处置结果说明长度需在10至500个字符之间")
    private String handleResult;
}
