package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交服务完工记录请求体
 */
@Data
public class SubmitExecutionRequest {
    private java.util.List<String> completedTasks;


    @NotBlank(message = "服务总结不能为空")
    @Size(min = 10, max = 1000, message = "服务总结长度须在10至1000个字符之间")
    private String serviceSummary;

    @Size(max = 500, message = "异常说明长度不能超过500个字符")
    private String abnormalNote;

    @Size(max = 500, message = "注意事项不能超过500字")
    private String careAdvice;
}
