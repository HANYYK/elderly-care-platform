package com.yilin.elderlycare.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 区域管理员新建社区请求体
 */
@Data
public class CommunityCreateRequest {

    @NotBlank(message = "请输入社区名称")
    @Size(min = 2, max = 50, message = "社区名称长度需在2到50个字符之间")
    private String communityName;

    @Size(max = 50, message = "省份长度不能超过50个字符")
    private String province;

    @Size(max = 50, message = "城市长度不能超过50个字符")
    private String city;

    @Size(max = 50, message = "区县长度不能超过50个字符")
    private String district;

    @Size(max = 255, message = "详细地址长度不能超过255个字符")
    private String address;

    @Size(max = 50, message = "负责人姓名长度不能超过50个字符")
    private String contactName;

    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "请输入正确的11位手机号或留空")
    private String contactPhone;

    @Size(max = 255, message = "备注长度不能超过255个字符")
    private String remark;
}
