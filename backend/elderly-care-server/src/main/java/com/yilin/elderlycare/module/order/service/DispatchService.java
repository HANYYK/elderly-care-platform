package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.common.security.StaffIdentityGuard;
import com.yilin.elderlycare.module.order.dto.DispatchRejectRequest;
import com.yilin.elderlycare.module.order.dto.DispatchRequest;
import com.yilin.elderlycare.module.order.dto.DispatchResultVO;
import com.yilin.elderlycare.module.order.dto.OrderReassignRequest;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceSkill;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.entity.StaffSkillRel;
import com.yilin.elderlycare.module.staff.mapper.ServiceSkillMapper;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffSkillRelMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 养老服务派单、接单与拒单业务服务（含排班原子占单与释放回退）
 */
@Service
@RequiredArgsConstructor
public class DispatchService {

    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final StaffScheduleMapper staffScheduleMapper;
    private final ServiceItemMapper serviceItemMapper;
    private final ServiceSkillMapper serviceSkillMapper;
    private final StaffSkillRelMapper staffSkillRelMapper;
    private final StaffRecommendService staffRecommendService;
    private final StaffIdentityGuard staffIdentityGuard;
    private final SysNotificationService sysNotificationService;

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public DispatchResultVO dispatchOrder(Long orderId, DispatchRequest request, LoginUser loginUser) {
        staffIdentityGuard.assertSchedulerOnly(loginUser);
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkDispatcherCommunityScope(order, loginUser, "无权为其他社区订单派单");

        if (!OrderStatus.PENDING_DISPATCH.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单状态不允许派单");
        }

        ServiceStaff staff = serviceStaffMapper.selectById(request.getStaffId());
        if (staff == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "所选服务人员不存在");
        }
        if (!Objects.equals(staff.getCommunityId(), order.getCommunityId())) {
            if (!isAreaAdmin(loginUser)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权跨社区指派服务人员");
            }
            throw new BusinessException(ResultCode.BAD_REQUEST, "所选服务人员与订单不在同一社区");
        }
        if (!"ACTIVE".equals(staff.getServiceStatus())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "所选服务人员当前不在岗");
        }

        // 检查技能覆盖：缺技能允许派单但返回 warning
        String warning = checkSkillCoverageWarning(order.getServiceItemId(), staff.getId());

        // 定位目标排班
        StaffSchedule targetSchedule = resolveTargetSchedule(order, staff.getId(), request.getScheduleId());

        // 占单前先按当前空闲排班计算推荐分，手动指定非推荐候选人员则存 0.00
        BigDecimal recommendScore = staffRecommendService.findScoreForStaff(order, staff.getId());

        // 原子占单（booked_orders < max_orders 防超卖）
        int locked = staffScheduleMapper.incrementBookedOrdersAtomically(targetSchedule.getId());
        if (locked == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该班次已满，请重选");
        }

        OrderDispatch dispatch = new OrderDispatch();
        dispatch.setOrderId(order.getId());
        dispatch.setStaffId(staff.getId());
        dispatch.setScheduleId(targetSchedule.getId());
        dispatch.setDispatcherUserId(loginUser.getUserId());
        dispatch.setRecommendScore(recommendScore);
        dispatch.setDispatchStatus("PENDING_ACCEPT");
        dispatch.setDispatchedAt(LocalDateTime.now());
        orderDispatchMapper.insert(dispatch);

        order.setOrderStatus(OrderStatus.DISPATCHED.name());
        int updatedOrder = serviceOrderMapper.updateById(order);
        if (updatedOrder == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 通知被派服务人员及时接单
        if (staff.getUserId() != null) {
            sysNotificationService.sendNotification(
                    staff.getUserId(),
                    "DISPATCH",
                    "新服务派单待接单",
                    String.format("社区已将订单 %s（预约日期 %s）指派给您，请及时在移动端确认接单。",
                            order.getOrderNo(), order.getAppointmentDate()),
                    order.getId());
        }

        DispatchResultVO result = new DispatchResultVO();
        result.setDispatchId(dispatch.getId());
        result.setOrderId(order.getId());
        result.setStaffId(staff.getId());
        result.setStaffName(staff.getStaffName());
        result.setScheduleId(targetSchedule.getId());
        result.setRecommendScore(recommendScore);
        result.setDispatchStatus(dispatch.getDispatchStatus());
        result.setWarning(warning);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void acceptDispatch(Long orderId, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkWorkerCommunityScope(order, loginUser, "无权操作其他社区派单");

        OrderDispatch dispatch = findLatestDispatchForAuth(orderId);
        checkWorkerIdentityIfBound(dispatch, loginUser);

        if (!OrderStatus.DISPATCHED.name().equals(order.getOrderStatus())
                || dispatch == null
                || !"PENDING_ACCEPT".equals(dispatch.getDispatchStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单状态不允许接单");
        }

        dispatch.setDispatchStatus("ACCEPTED");
        dispatch.setRespondedAt(LocalDateTime.now());
        orderDispatchMapper.updateById(dispatch);

        order.setOrderStatus(OrderStatus.ACCEPTED.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 接单后通知本社区调度员与老人/已审批绑定家属
        ServiceStaff staff = serviceStaffMapper.selectById(dispatch.getStaffId());
        String staffName = staff != null ? staff.getStaffName() : "服务人员";
        List<Long> dispatchers = serviceOrderMapper.selectCommunityStaffUserIds(order.getCommunityId());
        sysNotificationService.sendNotifications(
                dispatchers,
                "DISPATCH",
                "服务人员已确认接单",
                String.format("服务人员 %s 已接单（订单 %s，预约日期 %s）。",
                        staffName, order.getOrderNo(), order.getAppointmentDate()),
                order.getId());
        sysNotificationService.sendNotifications(
                sysNotificationService.resolveElderResidentReceivers(order.getElderId(), order.getRequesterUserId()),
                "ORDER",
                "服务人员已接单",
                String.format("服务人员 %s 已确认接单（订单 %s），将按预约时间上门为您服务。",
                        staffName, order.getOrderNo()),
                order.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void rejectDispatch(Long orderId, DispatchRejectRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkWorkerCommunityScope(order, loginUser, "无权操作其他社区派单");

        OrderDispatch dispatch = findLatestDispatchForAuth(orderId);
        checkWorkerIdentityIfBound(dispatch, loginUser);

        if (!OrderStatus.DISPATCHED.name().equals(order.getOrderStatus())
                || dispatch == null
                || !"PENDING_ACCEPT".equals(dispatch.getDispatchStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单状态不允许拒单");
        }

        dispatch.setDispatchStatus("REJECTED");
        dispatch.setRespondedAt(LocalDateTime.now());
        dispatch.setRejectReason(request.getRejectReason().trim());
        orderDispatchMapper.updateById(dispatch);

        // 释放排班占用名额（booked_orders - 1，FULL 同步恢复 AVAILABLE）
        if (dispatch.getScheduleId() != null) {
            staffScheduleMapper.decrementBookedOrdersAtomically(dispatch.getScheduleId());
        }

        // 订单回到待派单，支持重新派单
        order.setOrderStatus(OrderStatus.PENDING_DISPATCH.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 拒单后通知调度员重新派单，并告知老人/已审批家属
        ServiceStaff staff = serviceStaffMapper.selectById(dispatch.getStaffId());
        String staffName = staff != null ? staff.getStaffName() : "服务人员";
        String reason = dispatch.getRejectReason();
        List<Long> dispatchers = serviceOrderMapper.selectCommunityStaffUserIds(order.getCommunityId());
        sysNotificationService.sendNotifications(
                dispatchers,
                "DISPATCH",
                "服务人员已拒单，请重新派单",
                String.format("服务人员 %s 拒绝了订单 %s，拒单原因：%s。订单已退回待派单队列。",
                        staffName, order.getOrderNo(), reason),
                order.getId());
        sysNotificationService.sendNotifications(
                sysNotificationService.resolveElderResidentReceivers(order.getElderId(), order.getRequesterUserId()),
                "ORDER",
                "服务订单正在重新安排人员",
                String.format("您的服务订单 %s 因原安排人员临时不便已退回调度，社区将尽快为您重新指派服务人员。",
                        order.getOrderNo()),
                order.getId());
    }

    /**
     * 调度员对已派单未接单（DISPATCHED）的订单发起人工改派：
     * 原子将订单退回 PENDING_DISPATCH、原派单置为 REASSIGNED、释放原排班名额并通知原被派服务人员。
     */
    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void reassignDispatch(Long orderId, OrderReassignRequest request, LoginUser loginUser) {
        staffIdentityGuard.assertSchedulerOnly(loginUser);
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkDispatcherCommunityScope(order, loginUser, "无权改派其他社区订单");

        if (!OrderStatus.DISPATCHED.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅已派单待接单的订单支持人工改派");
        }

        OrderDispatch pendingDispatch = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT")
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
        if (pendingDispatch == null) {
            throw new BusinessException(ResultCode.CONFLICT, "未找到待接单的派单记录，请刷新后重试");
        }

        String reason = (request != null && StringUtils.hasText(request.getReason()))
                ? request.getReason().trim()
                : "调度员发起改派";

        // 原子条件更新订单与派单状态，确保并发改派或并发接单竞争下严格仅成功一次
        int revertedOrder = serviceOrderMapper.revertDispatchedOrderToPending(orderId);
        if (revertedOrder == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }
        int markedDispatch = orderDispatchMapper.markDispatchManualReassigned(
                pendingDispatch.getId(), LocalDateTime.now(), reason);
        if (markedDispatch == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "派单记录状态已变更，请刷新后重试");
        }

        if (pendingDispatch.getScheduleId() != null) {
            staffScheduleMapper.decrementBookedOrdersAtomically(pendingDispatch.getScheduleId());
        }

        ServiceStaff originalStaff = serviceStaffMapper.selectById(pendingDispatch.getStaffId());
        if (originalStaff != null && originalStaff.getUserId() != null) {
            sysNotificationService.sendNotification(
                    originalStaff.getUserId(),
                    "DISPATCH",
                    "派单已由社区改派取消",
                    String.format("订单 %s 已由社区调度员改派给其他人员（原因：%s），原派单已取消，无需前往。",
                            order.getOrderNo(), reason),
                    order.getId());
        }
    }

    private OrderDispatch findLatestDispatchForAuth(Long orderId) {
        OrderDispatch pending = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT")
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
        if (pending != null) {
            return pending;
        }
        return orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
    }

    private void checkWorkerIdentityIfBound(OrderDispatch dispatch, LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录状态已失效");
        }
        // 严格要求当前账号绑定了对应派单的服务人员档案（不放行 ADMIN 或未绑定账号）
        ServiceStaff operatorStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getUserId, loginUser.getUserId())
                        .last("LIMIT 1"));
        if (operatorStaff == null || (dispatch != null && !Objects.equals(operatorStaff.getId(), dispatch.getStaffId()))) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权响应指派给其他服务人员的派单");
        }
    }

    private StaffSchedule resolveTargetSchedule(ServiceOrder order, Long staffId, Long scheduleId) {
        if (scheduleId != null) {
            StaffSchedule schedule = staffScheduleMapper.selectById(scheduleId);
            if (schedule == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "指定排班记录不存在");
            }
            if (!Objects.equals(schedule.getStaffId(), staffId)
                    || !Objects.equals(schedule.getWorkDate(), order.getAppointmentDate())
                    || !Objects.equals(schedule.getShiftSlot(), order.getAppointmentSlot())) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "所选排班与服务人员或预约时段不匹配");
            }
            return schedule;
        }

        StaffSchedule schedule = staffScheduleMapper.selectOne(
                new LambdaQueryWrapper<StaffSchedule>()
                        .eq(StaffSchedule::getStaffId, staffId)
                        .eq(StaffSchedule::getWorkDate, order.getAppointmentDate())
                        .eq(StaffSchedule::getShiftSlot, order.getAppointmentSlot())
                        .last("LIMIT 1"));
        if (schedule == null) {
            throw new BusinessException(ResultCode.CONFLICT, "该人员在预约时段暂无可用排班，请先为该人员在该时段排班");
        }
        return schedule;
    }

    private String checkSkillCoverageWarning(Long serviceItemId, Long staffId) {
        ServiceItem item = serviceItemMapper.selectById(serviceItemId);
        if (item == null || !StringUtils.hasText(item.getRequiredSkillCode())) {
            return null;
        }
        ServiceSkill requiredSkill = serviceSkillMapper.selectOne(
                new LambdaQueryWrapper<ServiceSkill>()
                        .eq(ServiceSkill::getSkillCode, item.getRequiredSkillCode().trim())
                        .eq(ServiceSkill::getStatus, 1)
                        .last("LIMIT 1"));
        if (requiredSkill == null) {
            return null;
        }
        long count = staffSkillRelMapper.selectCount(
                new LambdaQueryWrapper<StaffSkillRel>()
                        .eq(StaffSkillRel::getStaffId, staffId)
                        .eq(StaffSkillRel::getSkillId, requiredSkill.getId()));
        if (count <= 0) {
            return "提示：该服务人员暂未关联所需技能「" + requiredSkill.getSkillName() + "」，请确认服务能力匹配";
        }
        return null;
    }

    private void checkDispatcherCommunityScope(ServiceOrder order, LoginUser loginUser, String message) {
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }
        if (!hasRole(loginUser, RoleCode.DISPATCHER)) {
            throw new BusinessException(ResultCode.FORBIDDEN, message);
        }
        Long commId = loginUser != null ? loginUser.getCommunityId() : null;
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, message);
        }
    }

    private void checkWorkerCommunityScope(ServiceOrder order, LoginUser loginUser, String message) {
        Long commId = loginUser != null ? loginUser.getCommunityId() : null;
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, message);
        }
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null
                && loginUser.getRoles().contains(roleCode);
    }
}
