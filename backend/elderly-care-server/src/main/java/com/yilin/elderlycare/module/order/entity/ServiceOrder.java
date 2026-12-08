package com.yilin.elderlycare.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 养老服务订单主表实体（含乐观锁版本号）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_order")
public class ServiceOrder extends BaseEntity {

    /** 唯一订单编号 */
    private String orderNo;

    /** 服务所属社区ID */
    private Long communityId;

    /** 被服务老人ID */
    private Long elderId;

    /** 预约下单人用户ID（老人或家属/代建社工） */
    private Long requesterUserId;

    /** 服务项目ID */
    private Long serviceItemId;

    /** 预约日期 */
    private LocalDate appointmentDate;

    /** 预约时段：MORNING/AFTERNOON/EVENING */
    private String appointmentSlot;

    /** 上门服务地址 */
    private String serviceAddress;

    /** 联系人电话 */
    private String contactPhone;

    /** 预约特殊说明 */
    private String remark;

    /** 订单参考金额（元，由服务端按服务项目实时定价计算） */
    private BigDecimal totalAmount;

    /** 订单生命周期状态 */
    private String orderStatus;

    /** 审核工作人员ID */
    private Long reviewerId;

    /** 审核时间 */
    private LocalDateTime reviewedAt;

    /** 审核意见/驳回原因 */
    private String reviewRemark;

    /** 取消原因 */
    private String cancelReason;

    /** 乐观锁版本号 */
    @Version
    private Integer version;
}
