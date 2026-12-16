package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 定时任务独立事务执行服务（避免同 Bean 自调用绕过 Spring @Transactional AOP 代理）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderTimeoutTxService {

    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final StaffScheduleMapper staffScheduleMapper;

    /**
     * 单条派单超时回退独立事务：
     * 先条件回退订单至 PENDING_DISPATCH -> 再条件更新派单 REASSIGNED -> 最后释放排班占单名额。
     * 任一后续步骤并发冲突均抛异常触发本单事务全量回滚，绝不产生状态分裂。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean revertSingleOverdueDispatch(OrderDispatch dispatch, LocalDateTime now) {
        int orderUpdated = serviceOrderMapper.revertDispatchedOrderToPending(dispatch.getOrderId());
        if (orderUpdated == 0) {
            log.warn("[定时任务] 订单状态已并发变化，跳过派单超时回退：dispatchId={}，orderId={}",
                    dispatch.getId(), dispatch.getOrderId());
            return false;
        }

        int dispatchUpdated = orderDispatchMapper.markDispatchTimeoutReassigned(dispatch.getId(), now);
        if (dispatchUpdated == 0) {
            throw new IllegalStateException("派单状态已并发变化，回滚订单状态: dispatchId=" + dispatch.getId());
        }

        if (dispatch.getScheduleId() != null) {
            staffScheduleMapper.decrementBookedOrdersAtomically(dispatch.getScheduleId());
        }
        return true;
    }

    @Transactional(rollbackFor = Exception.class)
    public int closeExpiredSchedulesForCommunity(Long communityId, LocalDate today, int batchLimit) {
        return staffScheduleMapper.closeExpiredIdleSchedulesByCommunity(communityId, today, batchLimit);
    }
}
