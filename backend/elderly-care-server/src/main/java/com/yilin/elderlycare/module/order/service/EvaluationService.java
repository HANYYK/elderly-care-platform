package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.order.dto.ConfirmRequest;
import com.yilin.elderlycare.module.order.dto.EvaluationRequest;
import com.yilin.elderlycare.module.order.dto.EvaluationVO;
import com.yilin.elderlycare.module.order.entity.ServiceEvaluation;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.ServiceEvaluationMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 服务完工确认、多维服务评价与人员评分回写服务
 */
@Service
@RequiredArgsConstructor
public class EvaluationService {
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;


    private final ServiceOrderMapper serviceOrderMapper;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceEvaluationMapper serviceEvaluationMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final ElderProfileMapper elderProfileMapper;
    private final SysUserMapper sysUserMapper;
    private final SysNotificationService sysNotificationService;

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void confirmOrder(Long orderId, ConfirmRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }

        checkConfirmPermission(order, loginUser);

        if (!OrderStatus.PENDING_CONFIRM.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单状态不允许确认完成");
        }

        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        if (record == null) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单缺少服务执行记录，无法确认完成");
        }

        record.setExecStatus("CONFIRMED");
        record.setConfirmedByUserId(loginUser.getUserId());
        record.setConfirmedAt(LocalDateTime.now());
        executionRecordMapper.updateById(record);

        order.setOrderStatus(OrderStatus.COMPLETED.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 通知执行服务人员订单已获确认完成
        ServiceStaff staff = serviceStaffMapper.selectById(record.getStaffId());
        if (staff != null && staff.getUserId() != null) {
            sysNotificationService.sendNotification(
                    staff.getUserId(),
                    "ORDER",
                    "服务已确认完成",
                    String.format("您执行的订单 %s 已获用户确认完成，感谢您的辛勤服务。", order.getOrderNo()),
                    order.getId());
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public EvaluationVO submitEvaluation(Long orderId, EvaluationRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }

        checkEvaluatePermission(order, loginUser);

        // 先检查是否已评价，避免对 EVALUATED 订单误报“服务未完成”
        ServiceEvaluation existing = serviceEvaluationMapper.selectOne(
                new LambdaQueryWrapper<ServiceEvaluation>()
                        .eq(ServiceEvaluation::getOrderId, orderId)
                        .last("LIMIT 1"));
        if (existing != null || OrderStatus.EVALUATED.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已评价");
        }

        if (!OrderStatus.COMPLETED.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "服务未完成，暂不能评价");
        }

        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        if (record == null) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单缺少执行记录，无法关联被评价服务人员");
        }

        ServiceStaff staff = serviceStaffMapper.selectById(record.getStaffId());
        if (staff == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "关联的服务人员档案不存在");
        }

        ServiceEvaluation evaluation = new ServiceEvaluation();
        evaluation.setOrderId(orderId);
        evaluation.setElderId(order.getElderId());
        evaluation.setStaffId(staff.getId());
        evaluation.setEvaluatorUserId(loginUser.getUserId());
        evaluation.setOverallScore(request.getOverallScore());
        evaluation.setPunctualityScore(request.getPunctualityScore());
        evaluation.setAttitudeScore(request.getAttitudeScore());
        evaluation.setCommentText(StringUtils.hasText(request.getCommentText()) ? request.getCommentText().trim() : null);

        try {
            serviceEvaluationMapper.insert(evaluation);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已评价");
        }

        if (evaluation.getOverallScore() <= 3) {
            jdbc.update("INSERT INTO service_follow_up(evaluation_id) VALUES(?)",evaluation.getId());
        }
        // 单条原子 SQL 基于全量有效评价重算均分，消除并发覆盖与累计舍入误差
        serviceStaffMapper.recalculateAvgRating(staff.getId());

        order.setOrderStatus(OrderStatus.EVALUATED.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 通知被评价服务人员收到新评价
        if (staff.getUserId() != null) {
            sysNotificationService.sendNotification(
                    staff.getUserId(),
                    "ORDER",
                    "收到新的服务评价",
                    String.format("您服务的订单 %s 收到用户评价（综合评分 %d 分），综合服务评分已同步更新。",
                            order.getOrderNo(), evaluation.getOverallScore()),
                    order.getId());
        }

        return toVO(evaluation);
    }

    public EvaluationVO getEvaluation(Long orderId, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkViewPermission(order, loginUser);

        ServiceEvaluation evaluation = serviceEvaluationMapper.selectOne(
                new LambdaQueryWrapper<ServiceEvaluation>()
                        .eq(ServiceEvaluation::getOrderId, orderId)
                        .last("LIMIT 1"));
        return evaluation != null ? toVO(evaluation) : null;
    }

    private void checkConfirmPermission(ServiceOrder order, LoginUser loginUser) {
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long commId = loginUser != null ? loginUser.getCommunityId() : null;
            if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权代确认其他社区服务订单");
            }
            return;
        }
        if (checkElderOrFamilyOwnership(order, loginUser)) {
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权确认该订单完成");
    }

    private void checkEvaluatePermission(ServiceOrder order, LoginUser loginUser) {
        if (checkElderOrFamilyOwnership(order, loginUser)) {
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "仅老人本人或已绑定家属可评价该订单");
    }

    private void checkViewPermission(ServiceOrder order, LoginUser loginUser) {
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long commId = loginUser != null ? loginUser.getCommunityId() : null;
            if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区订单评价");
            }
            return;
        }
        if (checkElderOrFamilyOwnership(order, loginUser)) {
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该订单评价");
    }

    private boolean checkElderOrFamilyOwnership(ServiceOrder order, LoginUser loginUser) {
        if (hasRole(loginUser, RoleCode.ELDER)) {
            Long selfElderId = serviceOrderMapper.selectElderIdByUserId(loginUser.getUserId());
            return Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || (selfElderId != null && Objects.equals(order.getElderId(), selfElderId));
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> boundElderIds = serviceOrderMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            return boundElderIds.contains(order.getElderId());
        }
        return false;
    }

    private EvaluationVO toVO(ServiceEvaluation evaluation) {
        ElderProfile elder = elderProfileMapper.selectById(evaluation.getElderId());
        ServiceStaff staff = serviceStaffMapper.selectById(evaluation.getStaffId());
        SysUser user = sysUserMapper.selectById(evaluation.getEvaluatorUserId());

        String evaluatorName = "-";
        if (user != null) {
            evaluatorName = StringUtils.hasText(user.getRealName()) ? user.getRealName() : user.getUsername();
        }

        EvaluationVO vo = new EvaluationVO();
        vo.setId(evaluation.getId());
        vo.setOrderId(evaluation.getOrderId());
        vo.setElderId(evaluation.getElderId());
        vo.setElderName(elder != null ? elder.getName() : "-");
        vo.setStaffId(evaluation.getStaffId());
        vo.setStaffName(staff != null ? staff.getStaffName() : "-");
        vo.setEvaluatorUserId(evaluation.getEvaluatorUserId());
        vo.setEvaluatorName(evaluatorName);
        vo.setOverallScore(evaluation.getOverallScore());
        vo.setPunctualityScore(evaluation.getPunctualityScore());
        vo.setAttitudeScore(evaluation.getAttitudeScore());
        vo.setCommentText(evaluation.getCommentText());
        vo.setCreateTime(evaluation.getCreateTime());
        return vo;
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }
}
