package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.elder.service.FamilyRelationService;
import com.yilin.elderlycare.module.order.dto.CareEvent;
import com.yilin.elderlycare.module.order.dto.OrderCreateRequest;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CareService {
    private final ServiceOrderService orders;
    private final ServiceOrderMapper mapper;
    private final FamilyRelationService relations;
    private final SysNotificationService notifications;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public List<CareEvent> timeline(Long elderId, int page, LoginUser user) {
        relations.assertCanOperateElder(elderId, user);
        if (page < 1 || page > 100000) throw invalid("页码无效");
        return mapper.careEvents(elderId, (page - 1) * 10);
    }

    @Transactional
    public void follow(Long id, String action, String result, LoginUser user) {
        ServiceOrder order = orders.findAndCheckAccess(id, user);
        boolean start = "start".equals(action);
        if (!start && !"close".equals(action)) throw invalid("无效操作");
        if (!(start ? "OPEN" : "PROCESSING").equals(order.getFollowStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "跟进状态已改变，请刷新");
        }
        if (start) {
            order.setFollowStatus("PROCESSING");
            order.setFollowStartedAt(LocalDateTime.now(ZONE));
            order.setFollowStartedBy(user.getUserId());
        } else {
            if (!StringUtils.hasText(result) || result.length() > 500) throw invalid("请填写500字以内的处理结果");
            order.setFollowStatus("CLOSED");
            order.setFollowClosedAt(LocalDateTime.now(ZONE));
            order.setFollowClosedBy(user.getUserId());
            order.setFollowResult(result.trim());
        }
        save(order);
        notifications.sendNotifications(notifications.resolveElderResidentReceivers(order.getElderId(), null),
                "ORDER", start ? "社区已受理服务异常" : "服务异常跟进已完成",
                "订单 " + order.getOrderNo() + " 的跟进进度已更新，请查看服务报告。", id);
    }

    @Transactional
    public Long bookPlan(OrderCreateRequest template, List<LocalDate> dates, LoginUser user) {
        if (template.getRequestId() == null || !dates.get(0).equals(template.getAppointmentDate())
                || !dates.equals(dates.stream().distinct().sorted().toList())
                || dates.get(dates.size() - 1).isAfter(LocalDate.now(ZONE).plusDays(90))) {
            throw invalid("请按日期升序选择未来90天内不重复的预约日期");
        }
        // 预约批次由创建人、客户端请求编号和日期集合共同标识，重复提交复用每笔订单。
        String key = user.getUserId() + ":" + template.getRequestId();
        String planId = stableId(key + dates);
        Long first = null;
        for (int i = 0; i < dates.size(); i++) {
            OrderCreateRequest child = new OrderCreateRequest();
            BeanUtils.copyProperties(template, child);
            child.setAppointmentDate(dates.get(i));
            child.setRequestId(i == 0 ? template.getRequestId() : stableId(key + ":" + i));
            Long id = orders.createOrder(child, user, planId);
            if (first == null) first = id;
        }
        return first;
    }

    private String stableId(String value) {
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
    }

    @Transactional
    public int changePlan(Long id, String action, LoginUser user) {
        ServiceOrder anchor = orders.findAndCheckAccess(id, user);
        if (anchor.getPlanId() == null || !Objects.equals(anchor.getRequesterUserId(), user.getUserId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅创建人可管理本人周期预约");
        }
        relations.assertCanOperateElder(anchor.getElderId(), user);
        if (!Set.of("pause", "resume", "cancel").contains(action)) throw invalid("无效操作");
        List<ServiceOrder> children = mapper.selectList(new LambdaQueryWrapper<ServiceOrder>()
                .eq(ServiceOrder::getPlanId, anchor.getPlanId())
                .eq(ServiceOrder::getRequesterUserId, user.getUserId())
                .orderByAsc(ServiceOrder::getId).last("FOR UPDATE"));
        LocalDateTime now = LocalDateTime.now(ZONE);
        int changed = 0;
        for (ServiceOrder child : children) {
            boolean paused = "PAUSED".equals(child.getOrderStatus());
            boolean pending = Set.of("PENDING_REVIEW", "PENDING_DISPATCH").contains(child.getOrderStatus());
            if (!paused && !pending) continue;
            if ("cancel".equals(action)) {
                child.setOrderStatus("CANCELLED");
                child.setCancelReason("用户取消后续周期预约");
            } else {
                if (paused != "resume".equals(action)) continue;
                if (child.getAppointmentDate().isBefore(now.toLocalDate())) continue;
                if (child.getAppointmentDate().equals(now.toLocalDate())
                        && !now.toLocalTime().isBefore(BookingRules.end(child.getAppointmentSlot()))) continue;
                child.setOrderStatus(paused ? (child.getReviewedAt() == null ? "PENDING_REVIEW" : "PENDING_DISPATCH") : "PAUSED");
            }
            save(child);
            changed++;
        }
        if (changed == 0) throw invalid("没有可变更的预约，已派单或已结束的时段无法暂停或恢复");
        String label = switch (action) { case "pause" -> "暂停"; case "resume" -> "恢复"; default -> "取消"; };
        notifications.sendNotifications(mapper.selectCommunityStaffUserIds(anchor.getCommunityId()), "ORDER",
                "周期预约已" + label, "用户已" + label + " " + changed + " 次预约，请刷新订单列表。", id);
        return changed;
    }

    private void save(ServiceOrder order) {
        if (mapper.updateById(order) != 1) throw new BusinessException(ResultCode.CONFLICT, "订单已变更，请刷新");
    }

    private BusinessException invalid(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}
