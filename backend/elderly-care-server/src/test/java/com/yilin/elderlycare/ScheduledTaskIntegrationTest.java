package com.yilin.elderlycare;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.order.task.OrderTimeoutScheduledTask;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.system.entity.SysNotification;
import com.yilin.elderlycare.module.system.mapper.SysNotificationMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 任务29：订单超时自动处理与过期排班清理定时任务幂等集成测试（直接调用 public 方法，不 sleep，事务自动回滚）
 */
@SpringBootTest
class ScheduledTaskIntegrationTest {

    @Autowired
    private OrderTimeoutScheduledTask scheduledTask;

    @Autowired
    private ServiceOrderMapper serviceOrderMapper;

    @Autowired
    private OrderDispatchMapper orderDispatchMapper;

    @Autowired
    private StaffScheduleMapper staffScheduleMapper;

    @Autowired
    private SysNotificationMapper sysNotificationMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Transactional
    @DisplayName("1. 审核超时 25h 订单仅触发社区 DISPATCHER 通知（不通知 WORKER）且不改订单状态，重复执行当日幂等")
    void reviewTimeoutScanShouldNotifyOnceIdempotentlyWithoutChangingOrderStatus() {
        // 在社区 2（仅有 staff02 user_id=3 一名 DISPATCHER）构造一条 25 小时前提交的待审核订单
        ServiceOrder overdueOrder = new ServiceOrder();
        overdueOrder.setOrderNo("ORD_SCHED_REV_25H");
        overdueOrder.setCommunityId(2L);
        overdueOrder.setElderId(2L);
        overdueOrder.setRequesterUserId(5L);
        overdueOrder.setServiceItemId(5L);
        overdueOrder.setAppointmentDate(LocalDate.now().plusDays(1));
        overdueOrder.setAppointmentSlot("MORNING");
        overdueOrder.setServiceAddress("翠湖雅苑3号楼202室");
        overdueOrder.setContactPhone("13800000005");
        overdueOrder.setTotalAmount(new BigDecimal("130.00"));
        overdueOrder.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
        overdueOrder.setVersion(0);
        serviceOrderMapper.insert(overdueOrder);

        // 同时在社区 1（有 DISPATCHER staff01=2 与 WORKER worker01=7/worker02=8）构造一条 25 小时前待审核订单
        ServiceOrder comm1Overdue = new ServiceOrder();
        comm1Overdue.setOrderNo("ORD_SCHED_REV_C1_25H");
        comm1Overdue.setCommunityId(1L);
        comm1Overdue.setElderId(1L);
        comm1Overdue.setRequesterUserId(4L);
        comm1Overdue.setServiceItemId(1L);
        comm1Overdue.setAppointmentDate(LocalDate.now().plusDays(1));
        comm1Overdue.setAppointmentSlot("MORNING");
        comm1Overdue.setServiceAddress("阳光花园1号楼101室");
        comm1Overdue.setContactPhone("13800000004");
        comm1Overdue.setTotalAmount(new BigDecimal("25.00"));
        comm1Overdue.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
        comm1Overdue.setVersion(0);
        serviceOrderMapper.insert(comm1Overdue);

        // 回拨 create_time 为 25 小时前（避开自动填充时间戳）
        jdbcTemplate.update(
                "UPDATE service_order SET create_time = ? WHERE id IN (?, ?)",
                LocalDateTime.now().minusHours(25), overdueOrder.getId(), comm1Overdue.getId());

        // 第一次扫描 → 社区 2 DISPATCHER(staff02, user_id=3) 收到 1 条通知；社区 1 仅 staff01(user_id=2) 收到，worker01/02 不收
        scheduledTask.reviewTimeoutScan();

        long firstCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 3L)
                        .eq(SysNotification::getBizId, overdueOrder.getId())
                        .eq(SysNotification::getNotifyType, "ORDER")
                        .eq(SysNotification::getTitle, OrderTimeoutScheduledTask.REVIEW_TIMEOUT_TITLE));
        assertEquals(1L, firstCount, "社区 DISPATCHER(staff02) 应收到 1 条审核超时提醒");

        long comm1DispatcherCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 2L)
                        .eq(SysNotification::getBizId, comm1Overdue.getId())
                        .eq(SysNotification::getTitle, OrderTimeoutScheduledTask.REVIEW_TIMEOUT_TITLE));
        assertEquals(1L, comm1DispatcherCount, "社区 1 DISPATCHER(staff01) 应收到 1 条审核超时提醒");

        long comm1WorkerCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .in(SysNotification::getReceiverUserId, 7L, 8L)
                        .eq(SysNotification::getBizId, comm1Overdue.getId()));
        assertEquals(0L, comm1WorkerCount, "WORKER(worker01/worker02) 不应收到审核超时提醒");

        // 订单状态绝不自动修改
        ServiceOrder reloaded = serviceOrderMapper.selectById(overdueOrder.getId());
        assertEquals(OrderStatus.PENDING_REVIEW.name(), reloaded.getOrderStatus());

        // 第二次扫描 → 同单当日幂等，通知数仍为 1
        scheduledTask.reviewTimeoutScan();
        long secondCount = sysNotificationMapper.selectCount(
                new LambdaQueryWrapper<SysNotification>()
                        .eq(SysNotification::getReceiverUserId, 3L)
                        .eq(SysNotification::getBizId, overdueOrder.getId())
                        .eq(SysNotification::getTitle, OrderTimeoutScheduledTask.REVIEW_TIMEOUT_TITLE));
        assertEquals(1L, secondCount, "同一订单同一天重复扫描必须幂等，不重复发送通知");
    }

    @Test
    @Transactional
    @DisplayName("2. 派单超时 3h 回退 REASSIGNED、排班释放回 AVAILABLE、订单回 PENDING_DISPATCH；重跑幂等且已接单不回退")
    void dispatchTimeoutScanShouldRevertIdempotentlyAndSkipAcceptedOrders() {
        // 场景 A：已超时 3h 的 PENDING_ACCEPT 派单 + FULL(booked=1, max=1) 排班 + DISPATCHED 订单
        StaffSchedule fullSchedule = new StaffSchedule();
        fullSchedule.setStaffId(1L);
        fullSchedule.setCommunityId(1L);
        fullSchedule.setWorkDate(LocalDate.now().plusDays(15));
        fullSchedule.setShiftSlot("EVENING");
        fullSchedule.setMaxOrders(1);
        fullSchedule.setBookedOrders(1);
        fullSchedule.setScheduleStatus("FULL");
        fullSchedule.setVersion(1);
        staffScheduleMapper.insert(fullSchedule);

        ServiceOrder dispatchedOrder = new ServiceOrder();
        dispatchedOrder.setOrderNo("ORD_SCHED_DISP_3H");
        dispatchedOrder.setCommunityId(1L);
        dispatchedOrder.setElderId(1L);
        dispatchedOrder.setRequesterUserId(6L);
        dispatchedOrder.setServiceItemId(1L);
        dispatchedOrder.setAppointmentDate(fullSchedule.getWorkDate());
        dispatchedOrder.setAppointmentSlot("EVENING");
        dispatchedOrder.setServiceAddress("阳光花园1号楼101室");
        dispatchedOrder.setContactPhone("13800000006");
        dispatchedOrder.setTotalAmount(new BigDecimal("25.00"));
        dispatchedOrder.setOrderStatus(OrderStatus.DISPATCHED.name());
        dispatchedOrder.setVersion(1);
        serviceOrderMapper.insert(dispatchedOrder);

        OrderDispatch overdueDispatch = new OrderDispatch();
        overdueDispatch.setOrderId(dispatchedOrder.getId());
        overdueDispatch.setStaffId(1L);
        overdueDispatch.setScheduleId(fullSchedule.getId());
        overdueDispatch.setDispatcherUserId(2L);
        overdueDispatch.setRecommendScore(new BigDecimal("92.00"));
        overdueDispatch.setDispatchStatus("PENDING_ACCEPT");
        overdueDispatch.setDispatchedAt(LocalDateTime.now().minusHours(3));
        orderDispatchMapper.insert(overdueDispatch);

        // 场景 B：已被接单（ACCEPTED）的订单，即便存在一条超时未响应的旧派单，也绝不能强行回退
        ServiceOrder acceptedOrder = new ServiceOrder();
        acceptedOrder.setOrderNo("ORD_SCHED_ACCEPTED");
        acceptedOrder.setCommunityId(1L);
        acceptedOrder.setElderId(1L);
        acceptedOrder.setRequesterUserId(6L);
        acceptedOrder.setServiceItemId(1L);
        acceptedOrder.setAppointmentDate(LocalDate.now().plusDays(16));
        acceptedOrder.setAppointmentSlot("MORNING");
        acceptedOrder.setServiceAddress("阳光花园1号楼101室");
        acceptedOrder.setContactPhone("13800000006");
        acceptedOrder.setTotalAmount(new BigDecimal("25.00"));
        acceptedOrder.setOrderStatus(OrderStatus.ACCEPTED.name());
        acceptedOrder.setVersion(2);
        serviceOrderMapper.insert(acceptedOrder);

        OrderDispatch staleDispatchOnAccepted = new OrderDispatch();
        staleDispatchOnAccepted.setOrderId(acceptedOrder.getId());
        staleDispatchOnAccepted.setStaffId(2L);
        staleDispatchOnAccepted.setScheduleId(null);
        staleDispatchOnAccepted.setDispatcherUserId(2L);
        staleDispatchOnAccepted.setRecommendScore(new BigDecimal("88.00"));
        staleDispatchOnAccepted.setDispatchStatus("PENDING_ACCEPT");
        staleDispatchOnAccepted.setDispatchedAt(LocalDateTime.now().minusHours(3));
        orderDispatchMapper.insert(staleDispatchOnAccepted);

        // 第一次执行扫描
        scheduledTask.dispatchTimeoutScan();

        // 断言场景 A：派单 REASSIGNED + 排班 booked=0 & AVAILABLE + 订单 PENDING_DISPATCH
        OrderDispatch reloadedDispatch = orderDispatchMapper.selectById(overdueDispatch.getId());
        assertEquals("REASSIGNED", reloadedDispatch.getDispatchStatus());
        assertEquals("派单超时未响应", reloadedDispatch.getRejectReason());
        assertNotNull(reloadedDispatch.getRespondedAt());

        StaffSchedule reloadedSchedule = staffScheduleMapper.selectById(fullSchedule.getId());
        assertEquals(0, reloadedSchedule.getBookedOrders());
        assertEquals("AVAILABLE", reloadedSchedule.getScheduleStatus());

        ServiceOrder reloadedOrder = serviceOrderMapper.selectById(dispatchedOrder.getId());
        assertEquals(OrderStatus.PENDING_DISPATCH.name(), reloadedOrder.getOrderStatus());

        // 断言场景 B：已接单订单未被回退
        ServiceOrder reloadedAcceptedOrder = serviceOrderMapper.selectById(acceptedOrder.getId());
        assertEquals(OrderStatus.ACCEPTED.name(), reloadedAcceptedOrder.getOrderStatus());
        OrderDispatch reloadedStaleDispatch = orderDispatchMapper.selectById(staleDispatchOnAccepted.getId());
        assertEquals("PENDING_ACCEPT", reloadedStaleDispatch.getDispatchStatus());

        // 第二次执行扫描：幂等无变化
        int secondReverted = scheduledTask.dispatchTimeoutScan();
        assertEquals(0, secondReverted);
        assertEquals(0, staffScheduleMapper.selectById(fullSchedule.getId()).getBookedOrders());
        assertEquals("AVAILABLE", staffScheduleMapper.selectById(fullSchedule.getId()).getScheduleStatus());
    }

    @Test
    @Transactional
    @DisplayName("3. 过期排班关闭仅关闭 work_date < 今天 且 booked_orders=0 的 AVAILABLE 排班")
    void expiredScheduleCloseScanShouldOnlyCloseIdlePastSchedules() {
        LocalDate pastDate = LocalDate.now().minusDays(5);

        StaffSchedule idlePast = new StaffSchedule();
        idlePast.setStaffId(1L);
        idlePast.setCommunityId(1L);
        idlePast.setWorkDate(pastDate);
        idlePast.setShiftSlot("EVENING");
        idlePast.setMaxOrders(2);
        idlePast.setBookedOrders(0);
        idlePast.setScheduleStatus("AVAILABLE");
        idlePast.setVersion(0);
        staffScheduleMapper.insert(idlePast);

        StaffSchedule bookedPast = new StaffSchedule();
        bookedPast.setStaffId(2L);
        bookedPast.setCommunityId(1L);
        bookedPast.setWorkDate(pastDate);
        bookedPast.setShiftSlot("EVENING");
        bookedPast.setMaxOrders(2);
        bookedPast.setBookedOrders(1);
        bookedPast.setScheduleStatus("AVAILABLE");
        bookedPast.setVersion(0);
        staffScheduleMapper.insert(bookedPast);

        scheduledTask.expiredScheduleCloseScan();

        assertEquals("OFF", staffScheduleMapper.selectById(idlePast.getId()).getScheduleStatus());
        assertEquals("AVAILABLE", staffScheduleMapper.selectById(bookedPast.getId()).getScheduleStatus());
    }
}
