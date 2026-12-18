package com.yilin.elderlycare.module.order.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.order.config.OrderTimeoutProperties;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.service.OrderTimeoutTxService;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 订单超时自动处理与过期排班清理定时任务（委托独立 TxService 执行事务，避免同类自调用绕过 AOP）
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderTimeoutScheduledTask {

    public static final String REVIEW_TIMEOUT_TITLE = "预约待审核超时提醒";
    private static final int SCAN_BATCH_LIMIT = 200;
    private static final int MAX_SCAN_BATCHES_PER_RUN = 50;
    private static final int EXPIRED_SCHEDULE_BATCH_LIMIT = 500;

    private final OrderTimeoutProperties properties;
    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final SysNotificationMapper sysNotificationMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final OrderTimeoutTxService orderTimeoutTxService;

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
     * 任务 1：审核超时提醒（不自动改订单状态，仅同日幂等向本社区 DISPATCHER 发站内通知）
     */
    public int reviewTimeoutScan() {
        long startMs = System.currentTimeMillis();
        LocalDateTime cutoff = LocalDateTime.now().minusHours(properties.getReviewTimeoutHours());
        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        log.info("[定时任务] 开始执行审核超时提醒扫描，阈值={}小时，截止时间={}",
                properties.getReviewTimeoutHours(), cutoff);

        Map<Long, List<Long>> communityDispatchers = new HashMap<>();
        int totalOverdue = 0;
        int notifiedCount = 0;
        long lastId = 0L;

        // 按主键游标分批扫全量，避免超过200笔后后续超时单被长期饥饿
        for (int batch = 0; batch < MAX_SCAN_BATCHES_PER_RUN; batch++) {
            List<ServiceOrder> overdueOrders = serviceOrderMapper.selectList(
                    new LambdaQueryWrapper<ServiceOrder>()
                            .eq(ServiceOrder::getOrderStatus, OrderStatus.PENDING_REVIEW.name())
                            .lt(ServiceOrder::getCreateTime, cutoff)
                            .gt(ServiceOrder::getId, lastId)
                            .orderByAsc(ServiceOrder::getId)
                            .last("LIMIT " + SCAN_BATCH_LIMIT));
            if (overdueOrders.isEmpty()) {
                break;
            }
            lastId = overdueOrders.get(overdueOrders.size() - 1).getId();
            totalOverdue += overdueOrders.size();

            Set<Long> allDispatcherIds = new HashSet<>();
            Set<Long> overdueOrderIds = new HashSet<>();
            for (ServiceOrder order : overdueOrders) {
                overdueOrderIds.add(order.getId());
                List<Long> dispatchers = communityDispatchers.computeIfAbsent(
                        order.getCommunityId(),
                        serviceOrderMapper::selectCommunityStaffUserIds);
                allDispatcherIds.addAll(dispatchers);
            }

            Set<String> sentTodayKeys = new HashSet<>();
            if (!allDispatcherIds.isEmpty() && !overdueOrderIds.isEmpty()) {
                List<SysNotification> existingList = sysNotificationMapper.selectList(
                        new LambdaQueryWrapper<SysNotification>()
                                .select(SysNotification::getReceiverUserId, SysNotification::getBizId)
                                .in(SysNotification::getReceiverUserId, allDispatcherIds)
                                .in(SysNotification::getBizId, overdueOrderIds)
                                .eq(SysNotification::getTitle, REVIEW_TIMEOUT_TITLE)
                                .ge(SysNotification::getCreateTime, todayStart));
                for (SysNotification item : existingList) {
                    sentTodayKeys.add(item.getReceiverUserId() + ":" + item.getBizId());
                }
            }

            for (ServiceOrder order : overdueOrders) {
                List<Long> staffUserIds = communityDispatchers.getOrDefault(order.getCommunityId(), List.of());
                for (Long staffUserId : staffUserIds) {
                    String key = staffUserId + ":" + order.getId();
                    if (sentTodayKeys.contains(key)) {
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
                    sentTodayKeys.add(key);
                    notifiedCount++;
                }
            }

            if (overdueOrders.size() < SCAN_BATCH_LIMIT) {
                break;
            }
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 审核超时提醒扫描结束，超时订单数={}，新发通知数={}，耗时={}ms",
                totalOverdue, notifiedCount, costMs);
        return notifiedCount;
    }

    /**
     * 任务 2：派单超时回退（每笔订单在独立事务内执行，避免单笔并发异常影响整批）
     */
    public int dispatchTimeoutScan() {
        long startMs = System.currentTimeMillis();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime cutoff = now.minusHours(properties.getDispatchTimeoutHours());
        log.info("[定时任务] 开始执行派单超时回退扫描，阈值={}小时，截止时间={}",
                properties.getDispatchTimeoutHours(), cutoff);

        int totalCandidates = 0;
        int revertedCount = 0;
        long lastId = 0L;

        // 使用主键游标翻页，防止异常/积压记录阻塞后续超时派单自动回退
        for (int batch = 0; batch < MAX_SCAN_BATCHES_PER_RUN; batch++) {
            List<OrderDispatch> overdueDispatches = orderDispatchMapper.selectList(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT")
                            .lt(OrderDispatch::getDispatchedAt, cutoff)
                            .gt(OrderDispatch::getId, lastId)
                            .orderByAsc(OrderDispatch::getId)
                            .last("LIMIT " + SCAN_BATCH_LIMIT));
            if (overdueDispatches.isEmpty()) {
                break;
            }
            lastId = overdueDispatches.get(overdueDispatches.size() - 1).getId();
            totalCandidates += overdueDispatches.size();

            for (OrderDispatch dispatch : overdueDispatches) {
                try {
                    if (orderTimeoutTxService.revertSingleOverdueDispatch(dispatch, now)) {
                        revertedCount++;
                    }
                } catch (Exception ex) {
                    log.warn("[定时任务] 单条派单超时回退失败并已回滚：dispatchId={}，orderId={}，reason={}",
                            dispatch.getId(), dispatch.getOrderId(), ex.getMessage());
                }
            }

            if (overdueDispatches.size() < SCAN_BATCH_LIMIT) {
                break;
            }
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 派单超时回退扫描结束，候选超时派单={}，实际回退数={}，耗时={}ms",
                totalCandidates, revertedCount, costMs);
        return revertedCount;
    }

    /**
     * 任务 3：过期排班关闭（按本社区范围分批关闭 work_date < 今天 且无占单的 AVAILABLE 排班）
     */
    public int expiredScheduleCloseScan() {
        long startMs = System.currentTimeMillis();
        LocalDate today = LocalDate.now();
        log.info("[定时任务] 开始执行过期排班关闭扫描，基准日期={}", today);

        List<CommunityInfo> communities = communityInfoMapper.selectList(
                new LambdaQueryWrapper<CommunityInfo>().orderByAsc(CommunityInfo::getId));

        int closedCount = 0;
        for (CommunityInfo community : communities) {
            closedCount += orderTimeoutTxService.closeExpiredSchedulesForCommunity(
                    community.getId(), today, EXPIRED_SCHEDULE_BATCH_LIMIT);
        }

        long costMs = System.currentTimeMillis() - startMs;
        log.info("[定时任务] 过期排班关闭扫描结束，覆盖社区数={}，关闭排班数={}，耗时={}ms",
                communities.size(), closedCount, costMs);
        return closedCount;
    }
}
