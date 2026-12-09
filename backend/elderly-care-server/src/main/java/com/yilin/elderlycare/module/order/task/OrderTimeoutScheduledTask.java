package com.yilin.elderlycare.module.order.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.order.config.OrderTimeoutProperties;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单超时自动处理与过期排班清理定时任务（Spring 原生 @Scheduled，全链路幂等）
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.schedule", name = "enabled", havingValue = "true")
public class OrderTimeoutScheduledTask {

    public static final String REVIEW_TIMEOUT_TITLE = "预约待审核超时提醒";
    private static final int EXPIRED_SCHEDULE_BATCH_LIMIT = 500;

    private final OrderTimeoutProperties properties;
    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final StaffScheduleMapper staffScheduleMapper;
    private final SysNotificationMapper sysNotificationMapper;
    private final CommunityInfoMapper communityInfoMapper;

    @Scheduled(cron = "${app.schedule.review-timeout-cron:0 */10 * * * ?}")
    public void scheduledReviewTimeout() {
        try {
            reviewTimeoutScan();
        } catch (Exception ex) {
            // 隔离单任务异常，防止阻塞其他定时扫描
            log.error("[定时任务] 审核超时提醒扫描异常", ex);
        }
    }

    @Scheduled(cron = "${app.schedule.dispatch-timeout-cron:0 */10 * * * ?}")
    public void scheduledDispatchTimeout() {
        try {
            dispatchTimeoutScan();
        } catch (Exception ex) {
            log.error("[定时任务] 派单超时回退扫描异常", ex);
        }
    }

    @Scheduled(cron = "${app.schedule.expired-schedule-cron:0 0 2 * * ?}")
    public void scheduledExpiredScheduleClose() {
        try {
            expiredScheduleCloseScan();
        } catch (Exception ex) {
            log.error("[定时任务] 过期排班关闭扫描异常", ex);
        }
    }

    /**
     * 任务 1：审核超时提醒（不自动改订单状态，仅同日幂等向本社区 STAFF 发站内通知）
     */
    @Transactional(rollbackFor = Exception.class)
    public int reviewTimeoutScan() {
        long startMs = System.currentTimeMillis();
        LocalDateTime cutoff = LocalDateTime.now().minusHours(properties.getReviewTimeoutHours());
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        log.info("[定时任务] 开始执行审核超时提醒扫描，阈值={}小时，截止时间={}",
                properties.getReviewTimeoutHours(), cutoff);

        List<ServiceOrder> overdueOrders = serviceOrderMapper.selectList(
                new LambdaQueryWrapper<ServiceOrder>()
                        .eq(ServiceOrder::getOrderStatus, OrderStatus.PENDING_REVIEW.name())
                        .lt(ServiceOrder::getCreateTime, cutoff)
                        .orderByAsc(ServiceOrder::getId));

        int notifiedCount = 0;
        for (ServiceOrder order : overdueOrders) {
            List<Long> staffUserIds = serviceOrderMapper.selectCommunityStaffUserIds(order.getCommunityId());
            for (Long staffUserId : staffUserIds) {
                long existingToday = sysNotificationMapper.selectCount(
                        new LambdaQueryWrapper<SysNotification>()
                                .eq(SysNotification::getReceiverUserId, staffUserId)
                                .eq(SysNotification::getBizId, order.getId())
                                .eq(SysNotification::getTitle, REVIEW_TIMEOUT_TITLE)
                                .ge(SysNotification::getCreateTime, todayStart));
                if (existingToday > 0) {
                    continue;
                }
                SysNotification notify = new SysNotification();
                notify.setReceiverUserId(staffUserId);
                notify.setNotifyType("ORDER");
                notify.setTitle(REVIEW_TIMEOUT_TITLE);
                notify.setContent(String.format(
                        "订单 %s 提交已超过 %d 小时仍处于待审核状态，请社区工作人员及时审核处理。",
                        order.getOrderNo(), properties.getReviewTimeoutHours()));
                notify.setBizId(order.getId());
                notify.setIsRead(0);
                sysNotificationMapper.insert(notify);
                notifiedCount++;
            }
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 审核超时提醒扫描结束，超时订单数={}，新发通知数={}，耗时={}ms",
                overdueOrders.size(), notifiedCount, costMs);
        return notifiedCount;
    }

    /**
     * 任务 2：派单超时回退（同一事务内原子条件更新派单→释放排班→回退订单至 PENDING_DISPATCH）
     */
    @Transactional(rollbackFor = Exception.class)
    public int dispatchTimeoutScan() {
        long startMs = System.currentTimeMillis();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = now.minusHours(properties.getDispatchTimeoutHours());
        log.info("[定时任务] 开始执行派单超时回退扫描，阈值={}小时，截止时间={}",
                properties.getDispatchTimeoutHours(), cutoff);

        List<OrderDispatch> overdueDispatches = orderDispatchMapper.selectList(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT")
                        .lt(OrderDispatch::getDispatchedAt, cutoff)
                        .orderByAsc(OrderDispatch::getId));

        int revertedCount = 0;
        for (OrderDispatch dispatch : overdueDispatches) {
            ServiceOrder order = serviceOrderMapper.selectById(dispatch.getOrderId());
            if (order == null || !OrderStatus.DISPATCHED.name().equals(order.getOrderStatus())) {
                log.warn("[定时任务] 订单已变更状态（跳过派单超时回退）：dispatchId={}，orderId={}，orderStatus={}",
                        dispatch.getId(), dispatch.getOrderId(),
                        order != null ? order.getOrderStatus() : "NULL");
                continue;
            }

            // 幂等条件更新：仅影响仍处于 PENDING_ACCEPT 的派单，已被并发接单/回退则 affected=0 直接跳过
            int dispatchUpdated = orderDispatchMapper.markDispatchTimeoutReassigned(dispatch.getId(), now);
            if (dispatchUpdated == 0) {
                continue;
            }

            // 条件更新订单回到待派单队列
            int orderUpdated = serviceOrderMapper.revertDispatchedOrderToPending(order.getId());
            if (orderUpdated == 0) {
                log.warn("[定时任务] 订单状态已并发变化，跳过排班释放：orderId={}", order.getId());
                continue;
            }

            // 释放占用的排班名额（booked_orders - 1，FULL 同步恢复 AVAILABLE）
            if (dispatch.getScheduleId() != null) {
                staffScheduleMapper.decrementBookedOrdersAtomically(dispatch.getScheduleId());
            }
            revertedCount++;
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 派单超时回退扫描结束，候选超时派单={}，实际回退数={}，耗时={}ms",
                overdueDispatches.size(), revertedCount, costMs);
        return revertedCount;
    }

    /**
     * 任务 3：过期排班关闭（按本社区范围分批关闭 work_date < 今天 且无占单的 AVAILABLE 排班，单社区每次最多 500 条）
     */
    @Transactional(rollbackFor = Exception.class)
    public int expiredScheduleCloseScan() {
        long startMs = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        log.info("[定时任务] 开始执行过期排班关闭扫描，基准日期={}", today);

        List<CommunityInfo> communities = communityInfoMapper.selectList(
                new LambdaQueryWrapper<CommunityInfo>().orderByAsc(CommunityInfo::getId));

        int closedCount = 0;
        for (CommunityInfo community : communities) {
            closedCount += staffScheduleMapper.closeExpiredIdleSchedulesByCommunity(
                    community.getId(), today, EXPIRED_SCHEDULE_BATCH_LIMIT);
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 过期排班关闭扫描结束，覆盖社区数={}，关闭排班数={}，耗时={}ms",
                communities.size(), closedCount, costMs);
        return closedCount;
    }
}
