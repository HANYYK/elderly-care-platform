package com.yilin.elderlycare.module.elder.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交社区养老需求辅助评估请求体（仅作社区养老服务参考，非医学诊断）
 */
@Data
public class AssessmentSubmitRequest {

    /** 日常活动辅助自理分（区间 0-100） */
    @NotNull(message = "日常活动辅助自理分不能为空")
    private Integer adlScore;

    /** 居家环境照护需求分（区间 0-50） */
    @NotNull(message = "居家环境照护需求分不能为空")
    private Integer livingRiskScore;

    /** 陪伴与社交支持需求分（区间 0-50） */
    @NotNull(message = "陪伴与社交支持需求分不能为空")
    private Integer socialSupportScore;

    /** 社区服务辅助评估补充说明（可选，非医学诊断） */
    @Size(max = 500, message = "辅助评估说明长度不能超过500个字符")
    private String assessmentNote;
}
