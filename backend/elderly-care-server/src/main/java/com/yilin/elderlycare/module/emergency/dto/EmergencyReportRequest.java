package com.yilin.elderlycare.module.emergency.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 紧急事件上报请求体
 */
@Data
public class EmergencyReportRequest {
    @jakarta.validation.constraints.Pattern(regexp="[a-zA-Z0-9_-]{8,64}")
    private String requestId;


    /** 涉事老人档案ID（必须是本人或已审核绑定的老人） */
    @NotNull(message = "涉事老人不能为空")
    private Long elderId;

    /** 事件类型：FALL / DISCOMFORT / DEVICE_ALERT / OTHER */
    @NotBlank(message = "事件类型不能为空")
    private String eventType;

    /** 严重程度：LOW / MEDIUM / HIGH（不传时默认 HIGH） */
    private String severityLevel;

    /** 发生地点描述 */
    @NotBlank(message = "发生地点不能为空")
    @Size(max = 255, message = "发生地点描述不能超过255个字符")
    private String locationText;

    /** 事件情况说明 */
    @NotBlank(message = "事件情况说明不能为空")
    @Size(max = 500, message = "事件情况说明不能超过500个字符")
    private String description;
}
