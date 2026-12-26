package com.yilin.elderlycare.common.constant;

import lombok.Getter;

/**
 * 养老服务订单全生命周期状态枚举（供第三阶段及前后端统一使用）
 */
@Getter
public enum OrderStatus {
    PAUSED("周期已暂停"),
    PENDING_REVIEW("待审核"),
    REVIEW_REJECTED("审核驳回"),
    PENDING_DISPATCH("待派单"),
    DISPATCHED("已派单待接单"),
    ACCEPTED("已接单待服务"),
    IN_SERVICE("服务执行中"),
    PENDING_CONFIRM("待用户确认"),
    COMPLETED("已完成待评价"),
    EVALUATED("已评价"),
    CANCELLED("已取消");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }
}
