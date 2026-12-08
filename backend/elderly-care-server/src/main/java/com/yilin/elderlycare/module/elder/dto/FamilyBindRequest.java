package com.yilin.elderlycare.module.elder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 家属提交绑定申请请求体（仅接收档案编号 elderCode，防止遍历任意 elderId）
 */
@Data
public class FamilyBindRequest {

    @NotBlank(message = "老人档案编号不能为空")
    @Size(max = 32, message = "老人档案编号长度不能超过32位")
    private String elderCode;

    @NotBlank(message = "亲属关系类型不能为空")
    private String relationType;

    /** 是否申请设为第一联系人：1-是，0-否（默认0） */
    private Integer isPrimary;
}
