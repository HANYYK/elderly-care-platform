package com.yilin.elderlycare.module.serviceitem.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 新增养老服务项目请求体
 */
@Data
public class ServiceItemCreateRequest {
    private String minimumLevel;


    @Size(max = 32, message = "项目编码不能超过32个字符")
    @Pattern(regexp = "^$|^[A-Za-z0-9_-]+$", message = "项目编码仅支持字母、数字、下划线或短横线")
    private String itemCode;

    private Long communityId;

    @NotBlank(message = "服务项目名称不能为空")
    @Size(max = 100, message = "服务项目名称不能超过100个字符")
    private String itemName;

    @NotBlank(message = "服务分类不能为空")
    private String category;

    @Size(max = 32, message = "所需技能编码不能超过32个字符")
    private String requiredSkillCode;

    @NotNull(message = "标准服务时长不能为空")
    @Min(value = 15, message = "服务时长不能少于15分钟")
    @Max(value = 240, message = "服务时长不能超过240分钟")
    private Integer durationMinutes;

    @NotNull(message = "参考收费标准不能为空")
    @DecimalMin(value = "0.00", message = "参考收费标准不能小于0")
    private BigDecimal price;

    @Min(value = 0, message = "补贴标识取值非法")
    @Max(value = 1, message = "补贴标识取值非法")
    private Integer subsidyEligible = 1;

    @Size(max = 500, message = "服务内容说明不能超过500个字符")
    private String description;

    @Min(value = 0, message = "上架状态取值非法")
    @Max(value = 1, message = "上架状态取值非法")
    private Integer status = 1;
}
