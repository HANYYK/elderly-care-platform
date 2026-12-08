package com.yilin.elderlycare.module.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 社区基础信息实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("community_info")
public class CommunityInfo extends BaseEntity {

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
