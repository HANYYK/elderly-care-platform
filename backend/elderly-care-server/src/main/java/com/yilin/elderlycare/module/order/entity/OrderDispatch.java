package com.yilin.elderlycare.module.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 服务订单派单记录实体
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("order_dispatch")
public class OrderDispatch extends BaseEntity {
    private String scoreSnapshot;


    /** 关联服务订单ID */
    private Long orderId;

    /** 指派服务人员ID */
    private Long staffId;

    /** 占用排班ID */
    private Long scheduleId;

    /** 派单操作人ID */
    private Long dispatcherUserId;

    /** 系统推荐匹配分（手动指定非推荐人员存 0.00） */
    private BigDecimal recommendScore;

    /** 派单状态：PENDING_ACCEPT/ACCEPTED/REJECTED/REASSIGNED/CANCELLED */
    private String dispatchStatus;

    /** 派单时间 */
    private LocalDateTime dispatchedAt;

    /** 接单/拒单响应时间 */
    private LocalDateTime respondedAt;

    /** 拒单原因 */
    private String rejectReason;
}
