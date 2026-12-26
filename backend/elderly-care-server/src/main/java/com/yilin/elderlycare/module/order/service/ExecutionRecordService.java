package com.yilin.elderlycare.module.order.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.file.service.FileStorageService;
import com.yilin.elderlycare.module.order.dto.CheckInRequest;
import com.yilin.elderlycare.module.order.dto.DepartRequest;
import com.yilin.elderlycare.module.order.dto.DepartResultVO;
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
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 服务执行记录业务服务（出发留痕、上门签到、完工提交与执行详情查询）
 * <p>
 * 合规说明：行踪轨迹属敏感个人信息，本服务仅记录订单执行期间的“出发”与“到达签到”两个离散工作节点，
 * 不采集服务中与下班后位置，不存储轨迹点序列；所有经纬度均允许为空。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionRecordService {

    private static final BigDecimal LNG_MIN = new BigDecimal("-180");
    private static final BigDecimal LNG_MAX = new BigDecimal("180");
    private static final BigDecimal LAT_MIN = new BigDecimal("-90");
    private static final BigDecimal LAT_MAX = new BigDecimal("90");
    public static final String DEPART_NOTIFY_TITLE = "服务人员已出发";
    public static final String DEPART_NOTIFY_CONTENT = "服务人员已出发前往，请留意上门服务";
    public static final String ARRIVE_NOTIFY_TITLE = "服务人员已到达";
    public static final String ARRIVE_NOTIFY_CONTENT = "服务人员已到达，即将开始服务";

    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final SysUserMapper sysUserMapper;
    private final SysNotificationService sysNotificationService;
    private final FileStorageService fileStorageService;

    /**
     * 服务人员出发留痕（幂等）：仅在 ACCEPTED 状态下由被指派人员触发，记录出发时间与可选坐标并通知老人/家属
     */
    @Transactional(rollbackFor = Exception.class)
    public DepartResultVO departOrder(Long orderId, DepartRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        OrderDispatch acceptedDispatch = findLatestAcceptedOrAssignedDispatch(orderId);
        checkExecutorPermission(order, acceptedDispatch != null ? acceptedDispatch.getStaffId() : null, loginUser);

        if (!OrderStatus.ACCEPTED.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "订单未接单，无法出发");
        }

        BigDecimal lng = request != null ? request.getLng() : null;
        BigDecimal lat = request != null ? request.getLat() : null;
        validateCoordinates(lng, lat);

        // 幂等处理：已记录出发时间则直接返回原值，不重复更新、不重发通知
        if (order.getDepartTime() != null) {
            return buildDepartResult(order);
        }

        // 截断至秒与 MySQL DATETIME 精度对齐，保证首次响应与幂等重试返回值完全一致
        order.setDepartTime(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        order.setDepartLng(lng);
        order.setDepartLat(lat);
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        pushOrderProgressNotifications(order, DEPART_NOTIFY_TITLE, DEPART_NOTIFY_CONTENT);
        return buildDepartResult(order);
    }

    @Transactional(rollbackFor = Exception.class)
    public ExecutionRecordVO checkIn(Long orderId, CheckInRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }

        OrderDispatch acceptedDispatch = findLatestAcceptedOrAssignedDispatch(orderId);
        checkExecutorPermission(order, acceptedDispatch != null ? acceptedDispatch.getStaffId() : null, loginUser);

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

        boolean privateVisit = "BATH".equals(order.getCategorySnapshot()) || "ESCORT".equals(order.getCategorySnapshot());
        if (privateVisit && (!Boolean.TRUE.equals(request.getArrivalConfirmed()) || StringUtils.hasText(request.getCheckInPhotoKey())))
            throw new BusinessException(ResultCode.BAD_REQUEST,"助浴与陪诊请确认到场，不接受现场照片");
        if (!privateVisit && !StringUtils.hasText(request.getCheckInPhotoKey()))
            throw new BusinessException(ResultCode.BAD_REQUEST,"请上传签到照片（不含人物）");
        String normalizedPhotoKey = privateVisit ? null : fileStorageService.requireExistingFileKey(
                request.getCheckInPhotoKey(), loginUser.getUserId());
        validateCoordinates(request.getLng(), request.getLat());

        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        ServiceExecutionRecord record = new ServiceExecutionRecord();
        record.setOrderId(orderId);
        record.setStaffId(acceptedDispatch.getStaffId());
        record.setCheckInTime(now);
        if (privateVisit) record.setArrivalConfirmed(true);
        if (!privateVisit) record.setCheckInPhotoUrl(FileStorageService.FILE_URL_PREFIX + normalizedPhotoKey);
        record.setCheckInLng(request.getLng());
        record.setCheckInLat(request.getLat());
        record.setExecStatus("IN_PROGRESS");

        try {
            executionRecordMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已签到");
        }

        // 同步原子回填 sys_file_upload.biz_id，持久化文件与订单单次归属绑定
        if (!privateVisit) fileStorageService.bindFileToOrder(normalizedPhotoKey, orderId, loginUser.getUserId());

        // 若接口调用跳过出发直接签到，自动补记 departTime 以保证时间线连续并统一推送到达通知
        if (order.getDepartTime() == null) {
            order.setDepartTime(now);
        }
        order.setOrderStatus(OrderStatus.IN_SERVICE.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        // 签到后向老人及已审批家属推送“已到达”通知（异常隔离不回滚主流程）
        pushOrderProgressNotifications(order, ARRIVE_NOTIFY_TITLE, ARRIVE_NOTIFY_CONTENT);

        return toVO(record);
    }

    @Transactional(rollbackFor = Exception.class)
    public ExecutionRecordVO submitExecution(Long orderId, SubmitExecutionRequest request, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }

        ServiceExecutionRecord record = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, orderId)
                        .last("LIMIT 1"));
        Long assignedStaffId = record != null ? record.getStaffId() : null;
        if (assignedStaffId == null) {
            OrderDispatch latestDispatch = findLatestAcceptedOrAssignedDispatch(orderId);
            assignedStaffId = latestDispatch != null ? latestDispatch.getStaffId() : null;
        }
        checkExecutorPermission(order, assignedStaffId, loginUser);

        if (!OrderStatus.IN_SERVICE.name().equals(order.getOrderStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前订单未处于服务执行中，不能提交完工");
        }
        if (record == null) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单尚未完成上门签到");
        }
        if (!"IN_PROGRESS".equals(record.getExecStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "该订单已提交完工，请勿重复提交");
        }

        record.setCheckOutTime(LocalDateTime.now());
        if (order.getServiceDetails()!=null) {
            var completed=request.getCompletedTasks()==null ? java.util.List.<String>of() : request.getCompletedTasks();
            String tasks;
            try { tasks=new com.fasterxml.jackson.databind.ObjectMapper().readTree(order.getServiceDetails()).path("tasks").asText(); }
            catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
            var expected=java.util.Arrays.asList(tasks.split("、"));
            if (!expected.containsAll(completed)) throw new BusinessException(ResultCode.BAD_REQUEST,"无效任务");
            if (!completed.containsAll(expected) && ("MEAL".equals(order.getCategorySnapshot()) || !StringUtils.hasText(request.getAbnormalNote())))
                throw new BusinessException(ResultCode.BAD_REQUEST,"送餐须全部完成，其他未完成事项请填写异常说明");
            record.setTaskResults(RequestDigest.json(completed));
        }
        record.setServiceSummary(request.getServiceSummary().trim());
        record.setCareAdvice(StringUtils.hasText(request.getCareAdvice()) ? request.getCareAdvice().trim() : null);
        record.setAbnormalNote(StringUtils.hasText(request.getAbnormalNote()) ? request.getAbnormalNote().trim() : null);
        record.setExecStatus("SUBMITTED");
        executionRecordMapper.updateById(record);

        if (record.getAbnormalNote() != null) order.setFollowStatus("OPEN");
        order.setOrderStatus(OrderStatus.PENDING_CONFIRM.name());
        int updated = serviceOrderMapper.updateById(order);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }

        if (record.getAbnormalNote() != null) {
            String message = "订单 " + order.getOrderNo() + " 有异常记录，请查看服务报告并跟进。";
            pushOrderProgressNotifications(order, "服务异常待跟进", message);
            sysNotificationService.sendNotifications(
                    serviceOrderMapper.selectCommunityStaffUserIds(order.getCommunityId()),
                    "ORDER", "服务异常待跟进", message, orderId);
        }

        // 完工后通知老人及已审批家属确认验收
        pushOrderProgressNotifications(
                order,
                "服务已完工，请确认验收",
                String.format("您的服务订单 %s 已由服务人员提交完工记录，请在订单详情中核对并确认完成。", order.getOrderNo()));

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

    private OrderDispatch findLatestAcceptedOrAssignedDispatch(Long orderId) {
        OrderDispatch acceptedDispatch = orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .eq(OrderDispatch::getDispatchStatus, "ACCEPTED")
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
        if (acceptedDispatch != null) {
            return acceptedDispatch;
        }
        return orderDispatchMapper.selectOne(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, orderId)
                        .orderByDesc(OrderDispatch::getId)
                        .last("LIMIT 1"));
    }

    private DepartResultVO buildDepartResult(ServiceOrder order) {
        DepartResultVO vo = new DepartResultVO();
        vo.setOrderId(order.getId());
        vo.setDepartTime(order.getDepartTime());
        vo.setDepartLng(order.getDepartLng());
        vo.setDepartLat(order.getDepartLat());
        return vo;
    }

    /**
     * 向老人账号、全部已审批绑定家属及代下单家属/老人去重推送出发/到达通知；
     * 通知失败仅记录错误日志，绝不回滚出发/签到留痕主事务。
     */
    private void pushOrderProgressNotifications(ServiceOrder order, String title, String content) {
        Set<Long> receiverIds = sysNotificationService.resolveElderResidentReceivers(
                order.getElderId(), order.getRequesterUserId());
        sysNotificationService.sendNotifications(receiverIds, "ORDER", title, content, order.getId());
    }

    public void checkExecutorPermission(ServiceOrder order, Long assignedStaffId, LoginUser loginUser) {
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录状态已失效");
        }
        Long commId = loginUser.getCommunityId();
        if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区订单执行");
        }
        ServiceStaff operatorStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getUserId, loginUser.getUserId())
                        .last("LIMIT 1"));
        if (operatorStaff == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前服务人员未绑定档案，无权执行订单");
        }
        if (assignedStaffId == null) {
            // 同社区已绑档服务人员访问尚未派单的订单，交由后续状态校验返回 409
            if (OrderStatus.PENDING_REVIEW.name().equals(order.getOrderStatus())
                    || OrderStatus.PENDING_DISPATCH.name().equals(order.getOrderStatus())) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "只有该订单被派单的服务人员可执行签到或完工提交");
        }
        if (!Objects.equals(operatorStaff.getId(), assignedStaffId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有该订单被派单的服务人员可执行签到或完工提交");
        }
    }

    private void checkViewPermission(ServiceOrder order, LoginUser loginUser) {
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return;
        }
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long commId = loginUser != null ? loginUser.getCommunityId() : null;
            if (commId == null || !Objects.equals(order.getCommunityId(), commId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区订单执行记录");
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.WORKER)) {
            ServiceStaff selfStaff = serviceStaffMapper.selectOne(
                    new LambdaQueryWrapper<ServiceStaff>()
                            .eq(ServiceStaff::getUserId, loginUser.getUserId())
                            .last("LIMIT 1"));
            if (selfStaff == null) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看执行记录");
            }
            long execCount = executionRecordMapper.selectCount(
                    new LambdaQueryWrapper<ServiceExecutionRecord>()
                            .eq(ServiceExecutionRecord::getOrderId, order.getId())
                            .eq(ServiceExecutionRecord::getStaffId, selfStaff.getId()));
            if (execCount > 0) {
                return;
            }
            long activeDispatchCount = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getOrderId, order.getId())
                            .eq(OrderDispatch::getStaffId, selfStaff.getId())
                            .in(OrderDispatch::getDispatchStatus, List.of("PENDING_ACCEPT", "ACCEPTED")));
            if (activeDispatchCount > 0) {
                return;
            }
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看他人订单执行记录");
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
            if (!boundElderIds.contains(order.getElderId())) {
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
        vo.setArrivalConfirmed(record.getArrivalConfirmed());
        vo.setCheckOutTime(record.getCheckOutTime());
        vo.setServiceMinutes(serviceMinutes);
        vo.setServiceSummary(record.getServiceSummary());
        vo.setTaskResults(record.getTaskResults());
        vo.setCareAdvice(record.getCareAdvice());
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
            throw new BusinessException(ResultCode.BAD_REQUEST, "经度超出合法范围（-180 至 180）");
        }
        if (lat != null && (lat.compareTo(LAT_MIN) < 0 || lat.compareTo(LAT_MAX) > 0)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "纬度超出合法范围（-90 至 90）");
        }
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }
}
