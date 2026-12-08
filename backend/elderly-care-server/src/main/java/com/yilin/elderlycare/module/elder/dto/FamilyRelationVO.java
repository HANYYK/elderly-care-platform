package com.yilin.elderlycare.module.elder.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 老人与家属绑定关系展示对象
 */
@Data
@Builder
public class FamilyRelationVO {

    private Long id;
    private Long elderId;
    private String elderCode;
    private String elderName;
    private String elderPhone;
    private String elderAddress;
    private Long communityId;
    private String communityName;
    private Long familyUserId;
    private String familyName;
    private String familyPhone;
    private String relationType;
    private Integer isPrimary;
    private String bindStatus;
    private Long reviewerId;
    private String reviewerName;
    private String reviewRemark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
