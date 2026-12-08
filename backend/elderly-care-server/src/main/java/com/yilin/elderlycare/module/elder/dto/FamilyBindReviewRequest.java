package com.yilin.elderlycare.module.elder.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 社区审核家属绑定申请请求体
 */
@Data
public class FamilyBindReviewRequest {

    @NotNull(message = "审核结果不能为空")
    private Boolean pass;

    @Size(max = 255, message = "审核备注不能超过255字")
    private String reviewRemark;
}
