package com.yilin.elderlycare.module.system.dto;

import lombok.Data;

/**
 * 社区基础信息展示对象（隐藏内部 deleted 字段并按角色控制联系方式）
 */
@Data
public class CommunityVO {

    private Long id;
    private String communityCode;
    private String communityName;
    private String province;
    private String city;
    private String district;
    private String address;
    private String contactName;
    private String contactPhone;
    private Integer status;
    private String remark;
}
