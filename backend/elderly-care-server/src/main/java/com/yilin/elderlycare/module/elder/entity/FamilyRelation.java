package com.yilin.elderlycare.module.elder.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 老人与家属关系绑定表实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("family_relation")
public class FamilyRelation extends BaseEntity {

    /** 老人档案ID */
    private Long elderId;

    /** 家属用户ID */
    private Long familyUserId;

    /** 亲属关系类型：SON/DAUGHTER/SPOUSE/OTHER */
    private String relationType;

    /** 是否第一联系人：1-是，0-否 */
    private Integer isPrimary;

    /** 绑定审核状态：PENDING/APPROVED/REJECTED */
    private String bindStatus;

    /** 审核人员用户ID */
    private Long reviewerId;

    /** 审核备注 */
    private String reviewRemark;
}
