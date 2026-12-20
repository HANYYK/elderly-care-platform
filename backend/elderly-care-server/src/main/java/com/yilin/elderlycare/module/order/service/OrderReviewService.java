package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.order.dto.ReviewRequest;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 养老服务订单审核业务服务
 */
@Service
@RequiredArgsConstructor
public class OrderReviewService {

    private final ServiceOrderMapper serviceOrderMapper;
    private final SysNotificationService sysNotificationService;

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void reviewOrder(Long orderId, ReviewRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkCommunityScope(order, loginUser);

        if (!OrderStatus.PENDING_REVIEW.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单状态不允许审核");
        }

        boolean pass = Boolean.TRUE.equals(request.getReviewPass());
        String remark = StringUtils.hasText(request.getReviewRemark()) ? request.getReviewRemark().trim() : null;
        if (!pass && !StringUtils.hasText(remark)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "审核驳回时必须填写驳回原因");
        }

        order.setOrderStatus(pass ? OrderStatus.PENDING_DISPATCH.name() : OrderStatus.REVIEW_REJECTED.name());
        order.setReviewerId(loginUser.getUserId());
        order.setReviewedAt(LocalDateTime.now());
        order.setReviewRemark(remark != null ? remark : (pass ? "审核通过" : null));

        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单已被其他操作人修改，请刷新后重试");
        }

        // 通知老人及已审批绑定家属审核结果
        String title = pass ? "服务预约审核已通过" : "服务预约审核未通过";
        String content = pass
                ? String.format("您的服务订单 %s 已通过社区审核，正在为您安排服务人员（审核意见：%s）。",
                order.getOrderNo(), order.getReviewRemark())
                : String.format("您的服务订单 %s 未通过社区审核，驳回原因：%s。",
                order.getOrderNo(), order.getReviewRemark());
        sysNotificationService.sendNotifications(
                sysNotificationService.resolveElderResidentReceivers(order.getElderId(), order.getRequesterUserId()),
                "ORDER",
                title,
                content,
                order.getId());
    }

    private void checkCommunityScope(ServiceOrder order, LoginUser loginUser) {
        if (SecurityScopeUtils.isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }
        Long commId = SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
        if (!Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权审核其他社区订单");
        }
    }
}
