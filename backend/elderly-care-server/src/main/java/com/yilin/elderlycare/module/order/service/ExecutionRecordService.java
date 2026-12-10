package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.dto.CheckInRequest;
import com.yilin.elderlycare.module.order.dto.ExecutionRecordVO;
import com.yilin.elderlycare.module.order.dto.SubmitExecutionRequest;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 服务执行记录业务服务（上门签到、完工提交与执行详情查询）
 */
@Service
@RequiredArgsConstructor
public class ExecutionRecordService {

    private static final BigDecimal LNG_MIN = new BigDecimal("-180");
    private static final BigDecimal LNG_MAX = new BigDecimal("180");
    private static final BigDecimal LAT_MIN = new BigDecimal("-90");
    private static final BigDecimal LAT_MAX = new BigDecimal("90");

    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final SysUserMapper sysUserMapper;
    private final FileStorageService fileStorageService;

    @Transactional(rollbackFor = Exception.class)
    public ExecutionRecordVO checkIn(Long orderId, CheckInRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }

        ServiceExecutionRecord existingRecord = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        if (existingRecord != null) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已签到");
        }

        if (!OrderStatus.ACCEPTED.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "订单未接单，不能签到");
        }

        OrderDispatch acceptedDispatch = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .eq(OrderDispatch::getDispatchStatus, "ACCEPTED")
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
        if (acceptedDispatch == null) {
            throw new BusinessException(ResultCode.CONFLICT, "未找到已确认接单的派单记录");
        }

        checkExecutorPermission(order, acceptedDispatch.getStaffId(), loginUser);

        // 校验服务签到凭证：照片必填，经纬度可选但须在合法范围内（不做地理围栏比对）
        if (request == null || !StringUtils.hasText(request.getCheckInPhotoKey())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请上传签到照片");
        }
        String normalizedPhotoKey = fileStorageService.requireExistingFileKey(request.getCheckInPhotoKey());
        validateCoordinates(request.getLng(), request.getLat());

        LocalDateTime now = LocalDateTime.now();
        ServiceExecutionRecord record = new ServiceExecutionRecord();
        record.setOrderId(orderId);
        record.setStaffId(acceptedDispatch.getStaffId());
        record.setCheckInTime(now);
        record.setCheckInPhotoUrl(FileStorageService.FILE_URL_PREFIX + normalizedPhotoKey);
        record.setCheckInLng(request.getLng());
        record.setCheckInLat(request.getLat());
        record.setExecStatus("IN_PROGRESS");

        try {
            executionRecordMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已签到");
        }

        // 同步回填 sys_file_upload.biz_id，持久化文件与订单归属绑定
        fileStorageService.bindFileToOrder(normalizedPhotoKey, orderId);

        order.setOrderStatus(OrderStatus.IN_SERVICE.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        return toVO(record);
    }

    @Transactional(rollbackFor = Exception.class)
    public ExecutionRecordVO submitExecution(Long orderId, SubmitExecutionRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        if (!OrderStatus.IN_SERVICE.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单未处于服务执行中，不能提交完工");
        }

        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        if (record == null) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单尚未完成上门签到");
        }
        if (!"IN_PROGRESS".equals(record.getExecStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已提交完工，请勿重复提交");
        }

        checkExecutorPermission(order, record.getStaffId(), loginUser);

        record.setCheckOutTime(LocalDateTime.now());
        record.setServiceSummary(request.getServiceSummary().trim());
        record.setAbnormalNote(StringUtils.hasText(request.getAbnormalNote()) ? request.getAbnormalNote().trim() : null);
        record.setExecStatus("SUBMITTED");
        executionRecordMapper.updateById(record);

        order.setOrderStatus(OrderStatus.PENDING_CONFIRM.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        return toVO(record);
    }

    public ExecutionRecordVO getExecutionRecord(Long orderId, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        checkViewPermission(order, loginUser);

        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        return record != null ? toVO(record) : null;
    }

    private void checkExecutorPermission(ServiceOrder order, Long assignedStaffId, LoginUser loginUser) {
        if (isAdmin(loginUser)) {
            return;
        }
        Long commId = loginUser != null ? loginUser.getCommunityId() : null;
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区订单执行");
        }
        ServiceStaff operatorStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getUserId, loginUser.getUserId())
                        .last("LIMIT 1"));
        if (operatorStaff == null || !Objects.equals(operatorStaff.getId(), assignedStaffId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有该订单被派单的服务人员可执行签到或完工提交");
        }
    }

    private void checkViewPermission(ServiceOrder order, LoginUser loginUser) {
        if (isAdmin(loginUser)) {
            return;
        }
        if (hasRole(loginUser, RoleCode.STAFF)) {
            Long commId = loginUser != null ? loginUser.getCommunityId() : null;
            if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区订单执行记录");
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.ELDER)) {
            Long selfElderId = serviceOrderMapper.selectElderIdByUserId(loginUser.getUserId());
            boolean allowed = Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || (selfElderId != null && Objects.equals(order.getElderId(), selfElderId));
            if (!allowed) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看他人订单执行记录");
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> boundElderIds = serviceOrderMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            boolean allowed = Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || boundElderIds.contains(order.getElderId());
            if (!allowed) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看未绑定老人的执行记录");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权查看执行记录");
    }

    private ExecutionRecordVO toVO(ServiceExecutionRecord record) {
        ServiceStaff staff = serviceStaffMapper.selectById(record.getStaffId());
        String confirmedByName = null;
        if (record.getConfirmedByUserId() != null) {
            SysUser user = sysUserMapper.selectById(record.getConfirmedByUserId());
            if (user != null) {
                confirmedByName = StringUtils.hasText(user.getRealName()) ? user.getRealName() : user.getUsername();
            }
        }

        Long serviceMinutes = null;
        if (record.getCheckInTime() != null && record.getCheckOutTime() != null) {
            serviceMinutes = Math.max(0L, Duration.between(record.getCheckInTime(), record.getCheckOutTime()).toMinutes());
        }

        ExecutionRecordVO vo = new ExecutionRecordVO();
        vo.setId(record.getId());
        vo.setOrderId(record.getOrderId());
        vo.setStaffId(record.getStaffId());
        vo.setStaffName(staff != null ? staff.getStaffName() : "-");
        vo.setCheckInTime(record.getCheckInTime());
        vo.setCheckOutTime(record.getCheckOutTime());
        vo.setServiceMinutes(serviceMinutes);
        vo.setServiceSummary(record.getServiceSummary());
        vo.setAbnormalNote(record.getAbnormalNote());
        vo.setExecStatus(record.getExecStatus());
        vo.setConfirmedByUserId(record.getConfirmedByUserId());
        vo.setConfirmedByName(confirmedByName);
        vo.setConfirmedAt(record.getConfirmedAt());
        vo.setCheckInPhotoUrl(record.getCheckInPhotoUrl());
        if (StringUtils.hasText(record.getCheckInPhotoUrl())
                && record.getCheckInPhotoUrl().startsWith(FileStorageService.FILE_URL_PREFIX)) {
            vo.setCheckInPhotoKey(record.getCheckInPhotoUrl().substring(FileStorageService.FILE_URL_PREFIX.length()));
        }
        vo.setCheckInLng(record.getCheckInLng());
        vo.setCheckInLat(record.getCheckInLat());
        vo.setCreateTime(record.getCreateTime());
        vo.setUpdateTime(record.getUpdateTime());
        return vo;
    }

    private void validateCoordinates(BigDecimal lng, BigDecimal lat) {
        if (lng != null && (lng.compareTo(LNG_MIN) < 0 || lng.compareTo(LNG_MAX) > 0)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "签到经度超出合法范围（-180 至 180）");
        }
        if (lat != null && (lat.compareTo(LAT_MIN) < 0 || lat.compareTo(LAT_MAX) > 0)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "签到纬度超出合法范围（-90 至 90）");
        }
    }

    private boolean isAdmin(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.ADMIN);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }
}
