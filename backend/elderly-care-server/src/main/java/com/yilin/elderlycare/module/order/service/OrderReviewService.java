package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.StaffIdentityGuard;
import com.yilin.elderlycare.module.order.dto.ReviewRequest;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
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
    private final StaffIdentityGuard staffIdentityGuard;

    @Transactional(rollbackFor = Exception.class)
    public void reviewOrder(Long orderId, ReviewRequest request, LoginUser loginUser) {
        staffIdentityGuard.assertSchedulerOnly(loginUser);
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
    }

    private void checkCommunityScope(ServiceOrder order, LoginUser loginUser) {
        if (loginUser != null && loginUser.getRoles() != null
                && loginUser.getRoles().contains(RoleCode.ADMIN)) {
            return;
        }
        Long commId = loginUser != null ? loginUser.getCommunityId() : null;
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权审核其他社区订单");
        }
    }
}
