package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交多维服务评价请求体
 */
@Data
public class EvaluationRequest {

    @NotNull(message = "综合评分不能为空")
    @Min(value = 1, message = "综合评分必须在1到5之间")
    @Max(value = 5, message = "综合评分必须在1到5之间")
    private Integer overallScore;

    @NotNull(message = "准时到达评分不能为空")
    @Min(value = 1, message = "准时到达评分必须在1到5之间")
    @Max(value = 5, message = "准时到达评分必须在1到5之间")
    private Integer punctualityScore;

    @NotNull(message = "服务态度评分不能为空")
    @Min(value = 1, message = "服务态度评分必须在1到5之间")
    @Max(value = 5, message = "服务态度评分必须在1到5之间")
    private Integer attitudeScore;

    @Size(max = 500, message = "评价内容长度不能超过500个字符")
    private String commentText;
}
