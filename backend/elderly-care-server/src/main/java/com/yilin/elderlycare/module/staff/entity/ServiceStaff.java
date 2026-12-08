package com.yilin.elderlycare.module.staff.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 社区服务人员档案实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_staff")
public class ServiceStaff extends BaseEntity {

    /** 关联登录账号ID（可空） */
    private Long userId;

    /** 所属服务社区ID */
    private Long communityId;

    /** 服务人员唯一工号 */
    private String staffCode;

    /** 服务人员姓名 */
    private String staffName;

    /** 联系电话 */
    private String phone;

    /** 性别：1-男，2-女 */
    private Integer gender;

    /** 岗位名称 */
    private String jobTitle;

    /** 从业年限 */
    private Integer workYears;

    /** 综合服务评分（1.00-5.00，仅由评价流程计算） */
    private BigDecimal avgRating;

    /** 在岗状态：ACTIVE-在岗/LEAVE-休假/INACTIVE-离岗 */
    private String serviceStatus;
}
