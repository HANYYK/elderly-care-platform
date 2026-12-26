package com.yilin.elderlycare.module.order.service;

import com.yilin.elderlycare.module.system.service.PrivacyService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.OrderStatus;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.common.util.CsvExportUtils;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.order.dto.OrderCancelRequest;
import com.yilin.elderlycare.module.order.dto.OrderCreateRequest;
import com.yilin.elderlycare.module.order.dto.OrderDetailVO;
import com.yilin.elderlycare.module.order.dto.OrderDispatchVO;
import com.yilin.elderlycare.module.order.dto.OrderQueryRequest;
import com.yilin.elderlycare.module.order.dto.OrderVO;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import com.yilin.elderlycare.module.order.entity.ServiceOrder;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceExecutionRecordMapper;
import com.yilin.elderlycare.module.order.mapper.ServiceOrderMapper;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.service.SysNotificationService;
import com.yilin.elderlycare.security.LoginUser;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 养老服务订单创建、多角色隔离查询与取消业务服务
 */
@Service
@RequiredArgsConstructor
public class ServiceOrderService {
    private final PrivacyService privacy;


    private static final Set<String> VALID_SLOTS = Set.of("MORNING", "AFTERNOON", "EVENING");
    private static final Set<String> VALID_ORDER_STATUSES = Arrays.stream(OrderStatus.values())
            .map(OrderStatus::name)
            .collect(Collectors.toSet());
    private static final DateTimeFormatter ORDER_NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ORDER_NO_RETRIES = 3;
    private static final int EXPORT_BATCH_SIZE = 200;
    private static final long MAX_EXPORT_ROWS = 5_000L;

    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public List<Map<String,Object>> familySummary(LoginUser user) {
        return jdbc.queryForList("""
            SELECT o.elder_id elderId, MAX(o.update_time) lastActivity,
              SUM(o.order_status IN ('PENDING_REVIEW','PENDING_DISPATCH','DISPATCHED','ACCEPTED','IN_SERVICE')) activeCount,
              SUM(o.order_status='PENDING_CONFIRM') confirmCount,
              SUM(o.order_status IN ('COMPLETED','EVALUATED')) completedCount
            FROM service_order o WHERE o.deleted=0 AND EXISTS
            (SELECT 1 FROM family_relation f WHERE f.family_user_id=? AND f.elder_id=o.elder_id AND f.deleted=0 AND f.bind_status='APPROVED')
            GROUP BY o.elder_id
            """,user.getUserId());
    }

    private final ServiceOrderMapper serviceOrderMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final ServiceExecutionRecordMapper executionRecordMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final ElderProfileMapper elderProfileMapper;
    private final ServiceItemMapper serviceItemMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserMapper sysUserMapper;
    private final SysNotificationService sysNotificationService;

    @Transactional(rollbackFor = Exception.class)
    public Long createOrder(OrderCreateRequest request, LoginUser loginUser) {
        return createOrder(request, loginUser, null);
    }

    Long createOrder(OrderCreateRequest request, LoginUser loginUser, String planId) {
        String slot = normalizeAndValidateSlot(request.getAppointmentSlot());
        ElderProfile elder = elderProfileMapper.selectOne(new LambdaQueryWrapper<ElderProfile>()
                .eq(ElderProfile::getId, request.getElderId()).last("FOR UPDATE"));
        if (elder == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "所选老人档案不存在");
        }
        if (!Integer.valueOf(1).equals(elder.getStatus())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "该老人档案已停用，无法预约服务");
        }
        checkCreateElderPermission(elder, loginUser);

        String hash = null;
        if (request.getRequestId()!=null) {
            hash = RequestDigest.of(request);
            ServiceOrder previous = serviceOrderMapper.selectOne(new LambdaQueryWrapper<ServiceOrder>()
                .eq(ServiceOrder::getRequesterUserId,loginUser.getUserId())
                .eq(ServiceOrder::getRequestId,request.getRequestId()).last("FOR UPDATE"));
            if(previous!=null) {
                if(!Objects.equals(planId, previous.getPlanId()) || !hash.equals(previous.getRequestHash())) throw new BusinessException(ResultCode.CONFLICT,"请求内容已变化，请重新预约");
                return previous.getId();
            }
        }
        ServiceItem item = serviceItemMapper.selectById(request.getServiceItemId());
        if (item == null
                || !Integer.valueOf(1).equals(item.getStatus())
                || (item.getCommunityId() != null && !Objects.equals(item.getCommunityId(), elder.getCommunityId()))) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "该服务项目在当前社区不可预约");
        }

        LocalDateTime now = LocalDateTime.now(ZONE);
        if (request.getAppointmentDate().isBefore(now.toLocalDate())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约日期不能早于今天");
        }
        if(BookingRules.available(request.getAppointmentDate(),slot,now) < item.getDurationMinutes())
            throw new BusinessException(ResultCode.BAD_REQUEST,"预约时段已结束或剩余时间不足");
        BookingRules.validate(item.getCategory(),request.getServiceDetails(),slot);
        var sameSlot = serviceOrderMapper.selectList(new LambdaQueryWrapper<ServiceOrder>()
            .eq(ServiceOrder::getElderId,elder.getId()).eq(ServiceOrder::getAppointmentDate,request.getAppointmentDate())
            .eq(ServiceOrder::getAppointmentSlot,slot)
            .notIn(ServiceOrder::getOrderStatus,"CANCELLED","REVIEW_REJECTED","COMPLETED","EVALUATED").last("FOR UPDATE"));
        if(sameSlot.stream().anyMatch(x->item.getId().equals(x.getServiceItemId())))
            throw new BusinessException(ResultCode.CONFLICT,"该老人此时段已经预约过相同服务");
        if(!sameSlot.isEmpty() && !request.isConfirmSlotConflict())
            throw new BusinessException(ResultCode.CONFLICT,"该时段已有其他服务，请确认是否继续预约");
        ServiceOrder entity = new ServiceOrder();
        entity.setPlanId(planId);
        entity.setRequestId(request.getRequestId());
        entity.setRequestHash(hash);
        entity.setDurationSnapshot(item.getDurationMinutes());
        entity.setCategorySnapshot(item.getCategory());
        if(request.getServiceDetails()!=null) entity.setServiceDetails(RequestDigest.json(request.getServiceDetails()));
        entity.setCommunityId(elder.getCommunityId());
        entity.setElderId(elder.getId());
        entity.setRequesterUserId(loginUser.getUserId());
        entity.setServiceItemId(item.getId());
        entity.setAppointmentDate(request.getAppointmentDate());
        entity.setAppointmentSlot(slot);
        entity.setServiceAddress(request.getServiceAddress().trim());
        entity.setContactPhone(request.getContactPhone().trim());
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);
        // 金额由服务端取服务项目实时收费标准，不采信前端传值
        entity.setTotalAmount(item.getPrice());
        entity.setOrderStatus(OrderStatus.PENDING_REVIEW.name());
        entity.setVersion(0);

        for (int attempt = 1; attempt <= MAX_ORDER_NO_RETRIES; attempt++) {
            entity.setOrderNo(generateUniqueOrderNo());
            try {
                serviceOrderMapper.insert(entity);
                // 通知本社区调度员有新预约待审核
                List<Long> dispatchers = serviceOrderMapper.selectCommunityStaffUserIds(elder.getCommunityId());
                String slotText = formatSlotLabel(slot);
                sysNotificationService.sendNotifications(
                        dispatchers,
                        "ORDER",
                        "新服务预约待审核",
                        String.format("老人 %s 预约了「%s」（%s %s，单号 %s），请及时审核。",
                                elder.getName(), item.getItemName(), entity.getAppointmentDate(), slotText, entity.getOrderNo()),
                        entity.getId());
                return entity.getId();
            } catch (DuplicateKeyException ex) {
                if (request.getRequestId() != null) {
                    ServiceOrder previous = serviceOrderMapper.selectOne(new LambdaQueryWrapper<ServiceOrder>()
                            .eq(ServiceOrder::getRequesterUserId, loginUser.getUserId())
                            .eq(ServiceOrder::getRequestId, request.getRequestId())
                            .last("FOR SHARE"));
                    if (previous != null) {
                        if (!Objects.equals(planId, previous.getPlanId()) || !Objects.equals(hash, previous.getRequestHash())) {
                            throw new BusinessException(ResultCode.CONFLICT, "请求内容已变化，请重新预约");
                        }
                        return previous.getId();
                    }
                }
                if (attempt == MAX_ORDER_NO_RETRIES) {
                    throw new BusinessException(ResultCode.CONFLICT, "系统繁忙，订单编号生成冲突，请重试");
                }
            }
        }
        throw new BusinessException(ResultCode.CONFLICT, "订单创建失败，请重试");
    }

    public PageResult<OrderVO> pageOrders(OrderQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ServiceOrder> wrapper = buildOrderQueryWrapper(query, loginUser);
        wrapper.orderByDesc(ServiceOrder::getCreateTime).orderByDesc(ServiceOrder::getId);

        Page<ServiceOrder> page = serviceOrderMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<ServiceOrder> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        List<OrderVO> voList = assembleOrderVOList(records);
        if (isAreaAdmin(loginUser) || SecurityScopeUtils.isDispatcher(loginUser) || SecurityScopeUtils.isWorker(loginUser))
            voList.forEach(this::maskOrder);
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    /**
     * 流式导出订单 CSV（先校验权限、范围与筛选参数，再按主键游标分页流式写入响应流）
     */
    public void exportOrders(OrderQueryRequest query,
                             LoginUser loginUser,
                             HttpServletResponse response) throws IOException {
        // 先预检权限与筛选参数合法性，再设置响应头
        privacy.export(loginUser,query.getCommunityId(),"EXPORT_ORDER",
                serviceOrderMapper.selectCount(buildOrderQueryWrapper(query, loginUser)));
        response.setHeader("Cache-Control","private, no-store");

        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));

        CsvExportUtils.prepareCsvResponse(response, "orders");
        OutputStream out = response.getOutputStream();
        CsvExportUtils.writeBom(out);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));

        CsvExportUtils.writeRow(writer, Arrays.asList(
                "订单编号", "所属社区", "老人姓名", "老人电话(后四位)", "服务项目", "服务分类",
                "预约日期", "预约时段", "联系人电话(后四位)", "订单金额(元)", "订单状态", "下单时间"
        ));

        Long lastId = null;
        long exportedCount = 0L;
        while (exportedCount < MAX_EXPORT_ROWS) {
            LambdaQueryWrapper<ServiceOrder> batchWrapper = buildOrderQueryWrapper(query, loginUser);
            if (lastId != null) {
                batchWrapper.lt(ServiceOrder::getId, lastId);
            }
            batchWrapper.orderByDesc(ServiceOrder::getId).last("LIMIT " + EXPORT_BATCH_SIZE);
            List<ServiceOrder> records = serviceOrderMapper.selectList(batchWrapper);
            if (records.isEmpty()) {
                break;
            }

            Set<Long> elderIds = records.stream().map(ServiceOrder::getElderId).filter(Objects::nonNull).collect(Collectors.toSet());
            Set<Long> itemIds = records.stream().map(ServiceOrder::getServiceItemId).filter(Objects::nonNull).collect(Collectors.toSet());
            Map<Long, ElderProfile> elderMap = elderIds.isEmpty() ? Collections.emptyMap()
                    : elderProfileMapper.selectByIds(elderIds).stream()
                    .collect(Collectors.toMap(ElderProfile::getId, e -> e, (a, b) -> a));
            Map<Long, ServiceItem> itemMap = itemIds.isEmpty() ? Collections.emptyMap()
                    : serviceItemMapper.selectByIds(itemIds).stream()
                    .collect(Collectors.toMap(ServiceItem::getId, i -> i, (a, b) -> a));

            for (ServiceOrder order : records) {
                if (exportedCount >= MAX_EXPORT_ROWS) {
                    break;
                }
                ElderProfile elder = elderMap.get(order.getElderId());
                ServiceItem item = itemMap.get(order.getServiceItemId());
                String amountStr = order.getTotalAmount() != null
                        ? order.getTotalAmount().setScale(2, RoundingMode.HALF_UP).toPlainString()
                        : "0.00";
                CsvExportUtils.writeRow(writer, Arrays.asList(
                        order.getOrderNo(),
                        communityMap.getOrDefault(order.getCommunityId(), "-"),
                        elder != null ? PrivacyService.name(elder.getName()) : "未知老人",
                        CsvExportUtils.maskPhoneLast4(elder != null ? elder.getPhone() : null),
                        item != null ? item.getItemName() : "已移除服务",
                        item != null ? translateCategory(item.getCategory()) : "-",
                        order.getAppointmentDate() != null ? order.getAppointmentDate().toString() : "",
                        translateSlot(order.getAppointmentSlot()),
                        CsvExportUtils.maskPhoneLast4(order.getContactPhone()),
                        amountStr,
                        translateOrderStatus(order.getOrderStatus()),
                        CsvExportUtils.formatDateTime(order.getCreateTime())
                ));
                exportedCount++;
            }
            writer.flush();
            if (records.size() < EXPORT_BATCH_SIZE) {
                break;
            }
            lastId = records.get(records.size() - 1).getId();
        }
        writer.flush();
    }

    /**
     * 构造复用的订单查询条件（含角色数据范围隔离与参数校验）
     */
    private LambdaQueryWrapper<ServiceOrder> buildOrderQueryWrapper(OrderQueryRequest query, LoginUser loginUser) {
        LambdaQueryWrapper<ServiceOrder> wrapper = new LambdaQueryWrapper<>();
        applyRoleScopeFilter(wrapper, query.getCommunityId(), loginUser);
        wrapper.eq(StringUtils.hasText(query.getPlanId()), ServiceOrder::getPlanId, query.getPlanId());
        if ("ACTIVE".equals(query.getFollowStatus())) {
            wrapper.in(ServiceOrder::getFollowStatus, "OPEN", "PROCESSING");
        } else if (StringUtils.hasText(query.getFollowStatus())) {
            wrapper.eq(ServiceOrder::getFollowStatus, query.getFollowStatus());
        }
        wrapper.eq(query.getElderId()!=null,ServiceOrder::getElderId,query.getElderId());

        if (query.getStatuses() != null && !query.getStatuses().isEmpty()) {
            List<String> normalized = query.getStatuses().stream()
                    .filter(StringUtils::hasText)
                    .map(s -> s.trim().toUpperCase(Locale.ROOT))
                    .toList();
            if (!normalized.isEmpty()) {
                if (!VALID_ORDER_STATUSES.containsAll(normalized)) {
                    throw new BusinessException(ResultCode.BAD_REQUEST, "订单状态筛选值非法");
                }
                wrapper.in(ServiceOrder::getOrderStatus, normalized);
            }
        }

        if (StringUtils.hasText(query.getOrderStatus())) {
            String status = query.getOrderStatus().trim().toUpperCase(Locale.ROOT);
            if (!VALID_ORDER_STATUSES.contains(status)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "订单状态筛选值非法");
            }
            wrapper.eq(ServiceOrder::getOrderStatus, status);
        }

        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(ServiceOrder::getOrderNo, kw)
                    .or().apply(
                            "EXISTS (SELECT 1 FROM elder_profile ep WHERE ep.id = service_order.elder_id AND ep.deleted = 0 AND ep.name LIKE {0})",
                            "%" + kw + "%"));
        }

        if (query.getDateFrom() != null) {
            wrapper.ge(ServiceOrder::getAppointmentDate, query.getDateFrom());
        }
        if (query.getDateTo() != null) {
            wrapper.le(ServiceOrder::getAppointmentDate, query.getDateTo());
        }

        // 仅对 DISPATCHER 生效的可选“仅看指派给我”筛选（WORKER 已在 applyRoleScopeFilter 中强制锁定）
        if (Boolean.TRUE.equals(query.getAssignedToMe())
                && !isAreaAdmin(loginUser)
                && hasRole(loginUser, RoleCode.DISPATCHER)) {
            restrictToOwnActiveDispatches(wrapper, loginUser);
        }
        return wrapper;
    }

    private void restrictToOwnActiveDispatches(LambdaQueryWrapper<ServiceOrder> wrapper, LoginUser loginUser) {
        ServiceStaff selfStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getUserId, loginUser.getUserId())
                        .last("LIMIT 1"));
        if (selfStaff == null) {
            wrapper.apply("1 = 0");
            return;
        }
        List<Long> assignedOrderIds = orderDispatchMapper.selectList(
                        new LambdaQueryWrapper<OrderDispatch>()
                                .eq(OrderDispatch::getStaffId, selfStaff.getId())
                                .in(OrderDispatch::getDispatchStatus, List.of("PENDING_ACCEPT", "ACCEPTED")))
                .stream()
                .map(OrderDispatch::getOrderId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (assignedOrderIds.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        wrapper.in(ServiceOrder::getId, assignedOrderIds);
    }

    private void maskOrder(OrderVO vo) {
        vo.setContactPhone(PrivacyService.phone(vo.getContactPhone()));
        vo.setElderPhone(PrivacyService.phone(vo.getElderPhone()));
        vo.setElderName(PrivacyService.name(vo.getElderName()));
        vo.setRequesterName(PrivacyService.name(vo.getRequesterName()));
        vo.setServiceAddress(vo.getCommunityName());
        vo.setRemark(null);
        vo.setFollowResult(null);
        if(vo instanceof OrderDetailVO detail) {
            detail.setElderAddress(vo.getCommunityName());
            detail.setServiceDetails(null);
        }
    }

    public OrderDetailVO getOrderDetail(Long id, LoginUser loginUser) {
        return detail(id,loginUser,false);
    }

    public OrderDetailVO detail(Long id, LoginUser loginUser, boolean reveal) {
        ServiceOrder order = findAndCheckAccess(id, loginUser);

        ElderProfile elder = elderProfileMapper.selectById(order.getElderId());
        ServiceItem item = serviceItemMapper.selectById(order.getServiceItemId());
        CommunityInfo community = communityInfoMapper.selectById(order.getCommunityId());

        List<OrderDispatch> dispatches = orderDispatchMapper.selectList(
                new LambdaQueryWrapper<OrderDispatch>()
                        .eq(OrderDispatch::getOrderId, id)
                        .orderByDesc(OrderDispatch::getId));

        Set<Long> userIds = new HashSet<>();
        if (order.getRequesterUserId() != null) userIds.add(order.getRequesterUserId());
        if (order.getReviewerId() != null) userIds.add(order.getReviewerId());
        for (OrderDispatch disp : dispatches) {
            if (disp.getDispatcherUserId() != null) userIds.add(disp.getDispatcherUserId());
        }
        Map<Long, String> userNameMap = loadUserNameMap(userIds);

        Set<Long> staffIds = dispatches.stream().map(OrderDispatch::getStaffId).collect(Collectors.toSet());
        Map<Long, String> staffNameMap = staffIds.isEmpty() ? Collections.emptyMap()
                : serviceStaffMapper.selectByIds(staffIds).stream()
                .collect(Collectors.toMap(ServiceStaff::getId, ServiceStaff::getStaffName, (a, b) -> a));

        OrderDetailVO vo = new OrderDetailVO();
        if (!SecurityScopeUtils.hasRole(loginUser,"WORKER") || Set.of("ACCEPTED","IN_SERVICE").contains(order.getOrderStatus()))
            vo.setServiceDetails(order.getServiceDetails());
        vo.setFollowStartedAt(order.getFollowStartedAt());
        vo.setFollowClosedAt(order.getFollowClosedAt());
        vo.setFollowResult(order.getFollowResult());
        fillBaseVO(vo, order, elder, item,
                community != null ? community.getCommunityName() : "-",
                userNameMap.getOrDefault(order.getRequesterUserId(), "-"));
        vo.setElderAddress(elder != null ? elder.getAddress() : "-");
        vo.setReviewerId(order.getReviewerId());
        vo.setReviewerName(order.getReviewerId() != null ? userNameMap.getOrDefault(order.getReviewerId(), "-") : null);
        vo.setReviewedAt(order.getReviewedAt());
        vo.setReviewRemark(order.getReviewRemark());
        vo.setCancelReason(order.getCancelReason());
        vo.setDepartTime(order.getDepartTime());
        ServiceExecutionRecord execRecord = executionRecordMapper.selectOne(
                new LambdaQueryWrapper<ServiceExecutionRecord>()
                        .eq(ServiceExecutionRecord::getOrderId, id)
                        .last("LIMIT 1"));
        LocalDateTime checkInTime = execRecord != null ? execRecord.getCheckInTime() : null;
        vo.setCheckInTime(checkInTime);
        if (order.getDepartTime() != null && checkInTime != null) {
            vo.setTravelMinutes(Math.max(0L, Duration.between(order.getDepartTime(), checkInTime).toMinutes()));
        } else {
            vo.setTravelMinutes(null);
        }
        vo.setVersion(order.getVersion());
        vo.setDispatches(dispatches.stream().map(disp -> {
            OrderDispatchVO dVo = new OrderDispatchVO();
            dVo.setId(disp.getId());
            dVo.setOrderId(disp.getOrderId());
            dVo.setStaffId(disp.getStaffId());
            dVo.setStaffName(staffNameMap.getOrDefault(disp.getStaffId(), "-"));
            dVo.setScheduleId(disp.getScheduleId());
            dVo.setDispatcherUserId(disp.getDispatcherUserId());
            dVo.setDispatcherName(userNameMap.getOrDefault(disp.getDispatcherUserId(), "-"));
            dVo.setRecommendScore(disp.getRecommendScore());
            dVo.setDispatchStatus(disp.getDispatchStatus());
            dVo.setDispatchedAt(disp.getDispatchedAt());
            dVo.setRespondedAt(disp.getRespondedAt());
            dVo.setRejectReason(disp.getRejectReason());
            return dVo;
        }).toList());
        boolean worker=SecurityScopeUtils.isWorker(loginUser);
        boolean manager=isAreaAdmin(loginUser) || SecurityScopeUtils.isDispatcher(loginUser);
        if (worker || manager) {
            boolean executing=worker && Set.of("ACCEPTED","IN_SERVICE").contains(order.getOrderStatus())
                    && !dispatches.isEmpty() && "ACCEPTED".equals(dispatches.get(0).getDispatchStatus());
            if (executing || (!worker && reveal && loginUser.getPermissions().contains("privacy:sensitive:view")))
                privacy.access(loginUser,order.getCommunityId(),"VIEW_ORDER",id);
            else maskOrder(vo);
        }
        return vo;
    }

    @Transactional(rollbackFor = Exception.class)
    public void cancelOrder(Long id, OrderCancelRequest request, LoginUser loginUser) {
        ServiceOrder existing = findAndCheckAccess(id, loginUser);

        String status = existing.getOrderStatus();
        if (!OrderStatus.PENDING_REVIEW.name().equals(status)
                && !OrderStatus.PENDING_DISPATCH.name().equals(status)) {
            throw new BusinessException(ResultCode.CONFLICT, "当前状态不允许取消");
        }

        existing.setOrderStatus(OrderStatus.CANCELLED.name());
        existing.setCancelReason(request.getCancelReason().trim());

        int updated = serviceOrderMapper.updateById(existing);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "订单状态已变更，请刷新后重试");
        }
        // 同步关闭关联未完成派单（若已有派单记录）
        serviceOrderMapper.cancelActiveDispatchesByOrderId(id);

        // 取消通知：调度员代取消通知老人及家属，老人/家属取消通知本社区调度员
        String reason = existing.getCancelReason();
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            sysNotificationService.sendNotifications(
                    sysNotificationService.resolveElderResidentReceivers(existing.getElderId(), existing.getRequesterUserId()),
                    "ORDER",
                    "服务订单已由社区取消",
                    String.format("您的服务订单 %s 已由社区调度员取消，取消原因：%s。", existing.getOrderNo(), reason),
                    existing.getId());
        } else {
            List<Long> dispatchers = serviceOrderMapper.selectCommunityStaffUserIds(existing.getCommunityId());
            sysNotificationService.sendNotifications(
                    dispatchers,
                    "ORDER",
                    "服务订单已被用户取消",
                    String.format("订单 %s 已由下单方取消，取消原因：%s。", existing.getOrderNo(), reason),
                    existing.getId());
        }
    }

    private String formatSlotLabel(String slot) {
        if ("MORNING".equals(slot)) {
            return "上午";
        }
        if ("AFTERNOON".equals(slot)) {
            return "下午";
        }
        if ("EVENING".equals(slot)) {
            return "晚间";
        }
        return "预约时段";
    }

    private void checkCreateElderPermission(ElderProfile elder, LoginUser loginUser) {
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long staffCommId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(elder.getCommunityId(), staffCommId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权为其他社区老人代建预约");
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.ELDER)) {
            if (!Objects.equals(elder.getUserId(), loginUser.getUserId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "只能为本人或已绑定老人预约");
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            long count = serviceOrderMapper.countApprovedFamilyRelation(elder.getId(), loginUser.getUserId());
            if (count <= 0) {
                throw new BusinessException(ResultCode.FORBIDDEN, "只能为本人或已绑定老人预约");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "当前账号无权提交服务预约");
    }

    private void applyRoleScopeFilter(LambdaQueryWrapper<ServiceOrder> wrapper,
                                      Long requestedCommunityId,
                                      LoginUser loginUser) {
        if (isAreaAdmin(loginUser)) {
            if (requestedCommunityId != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, requestedCommunityId);
                wrapper.eq(ServiceOrder::getCommunityId, requestedCommunityId);
            } else {
                SecurityScopeUtils.applyCommunityScope(wrapper, loginUser, ServiceOrder::getCommunityId);
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            // DISPATCHER 强制隔离本社区订单
            wrapper.eq(ServiceOrder::getCommunityId, requireStaffCommunityId(loginUser));
            return;
        }
        if (hasRole(loginUser, RoleCode.WORKER)) {
            // WORKER 始终强制隔离为派给本人的有效派单订单，不依赖前端参数
            restrictToOwnActiveDispatches(wrapper, loginUser);
            return;
        }
        if (hasRole(loginUser, RoleCode.ELDER)) {
            // 统一按「本人下单 或 关联本人老人档案」过滤，兼顾老人自约与家属代约查看
            Long selfElderId = serviceOrderMapper.selectElderIdByUserId(loginUser.getUserId());
            if (selfElderId != null) {
                wrapper.and(w -> w.eq(ServiceOrder::getRequesterUserId, loginUser.getUserId())
                        .or().eq(ServiceOrder::getElderId, selfElderId));
            } else {
                wrapper.eq(ServiceOrder::getRequesterUserId, loginUser.getUserId());
            }
            return;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> boundElderIds = serviceOrderMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (!boundElderIds.isEmpty()) {
                wrapper.in(ServiceOrder::getElderId, boundElderIds);
            } else {
                wrapper.apply("1 = 0");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权访问订单列表");
    }

    ServiceOrder findAndCheckAccess(Long orderId, LoginUser loginUser) {
        ServiceOrder order = serviceOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务订单不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, order.getCommunityId());
            return order;
        }
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long staffCommId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(order.getCommunityId(), staffCommId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问其他社区订单");
            }
            return order;
        }
        if (hasRole(loginUser, RoleCode.WORKER)) {
            ServiceStaff selfStaff = serviceStaffMapper.selectOne(
                    new LambdaQueryWrapper<ServiceStaff>()
                            .eq(ServiceStaff::getUserId, loginUser.getUserId())
                            .last("LIMIT 1"));
            if (selfStaff == null) {
                throw new BusinessException(ResultCode.FORBIDDEN, "当前服务人员未绑定档案，无权访问订单");
            }
            long activeDispatchCount = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getOrderId, orderId)
                            .eq(OrderDispatch::getStaffId, selfStaff.getId())
                            .in(OrderDispatch::getDispatchStatus, List.of("PENDING_ACCEPT", "ACCEPTED")));
            if (activeDispatchCount <= 0) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问未指派给本人的订单");
            }
            return order;
        }
        if (hasRole(loginUser, RoleCode.ELDER)) {
            Long selfElderId = serviceOrderMapper.selectElderIdByUserId(loginUser.getUserId());
            boolean allowed = Objects.equals(order.getRequesterUserId(), loginUser.getUserId())
                    || (selfElderId != null && Objects.equals(order.getElderId(), selfElderId));
            if (!allowed) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问他人订单");
            }
            return order;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> boundElderIds = serviceOrderMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (!boundElderIds.contains(order.getElderId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问未绑定老人的订单");
            }
            return order;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该订单");
    }

    private List<OrderVO> assembleOrderVOList(List<ServiceOrder> orders) {
        Set<Long> elderIds = orders.stream().map(ServiceOrder::getElderId).collect(Collectors.toSet());
        Set<Long> itemIds = orders.stream().map(ServiceOrder::getServiceItemId).collect(Collectors.toSet());
        Set<Long> userIds = orders.stream().map(ServiceOrder::getRequesterUserId).collect(Collectors.toSet());

        Map<Long, ElderProfile> elderMap = elderIds.isEmpty() ? Collections.emptyMap()
                : elderProfileMapper.selectByIds(elderIds).stream()
                .collect(Collectors.toMap(ElderProfile::getId, e -> e, (a, b) -> a));
        Map<Long, ServiceItem> itemMap = itemIds.isEmpty() ? Collections.emptyMap()
                : serviceItemMapper.selectByIds(itemIds).stream()
                .collect(Collectors.toMap(ServiceItem::getId, i -> i, (a, b) -> a));
        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
        Map<Long, String> userNameMap = loadUserNameMap(userIds);

        return orders.stream().map(order -> {
            OrderVO vo = new OrderVO();
            fillBaseVO(vo, order,
                    elderMap.get(order.getElderId()),
                    itemMap.get(order.getServiceItemId()),
                    communityMap.getOrDefault(order.getCommunityId(), "-"),
                    userNameMap.getOrDefault(order.getRequesterUserId(), "-"));
            return vo;
        }).toList();
    }

    private Map<Long, String> loadUserNameMap(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return sysUserMapper.selectByIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId,
                        u -> StringUtils.hasText(u.getRealName()) ? u.getRealName() : u.getUsername(),
                        (a, b) -> a));
    }

    private void fillBaseVO(OrderVO vo,
                            ServiceOrder order,
                            ElderProfile elder,
                            ServiceItem item,
                            String communityName,
                            String requesterName) {
        vo.setId(order.getId());
        vo.setOrderNo(order.getOrderNo());
        vo.setDurationSnapshot(order.getDurationSnapshot());
        vo.setCategorySnapshot(order.getCategorySnapshot());
        vo.setCommunityId(order.getCommunityId());
        vo.setCommunityName(communityName);
        vo.setElderId(order.getElderId());
        vo.setElderName(elder != null ? elder.getName() : "未知老人");
        vo.setElderPhone(elder != null ? elder.getPhone() : "-");
        vo.setRequesterUserId(order.getRequesterUserId());
        vo.setRequesterName(requesterName);
        vo.setServiceItemId(order.getServiceItemId());
        vo.setServiceItemName(item != null ? item.getItemName() : "已移除服务");
        vo.setServiceItemCategory(item != null ? item.getCategory() : "-");
        vo.setServiceItemPrice(item != null ? item.getPrice() : order.getTotalAmount());
        vo.setAppointmentDate(order.getAppointmentDate());
        vo.setAppointmentSlot(order.getAppointmentSlot());
        vo.setServiceAddress(order.getServiceAddress());
        vo.setContactPhone(order.getContactPhone());
        vo.setRemark(order.getRemark());
        vo.setTotalAmount(order.getTotalAmount());
        vo.setOrderStatus(order.getOrderStatus());
        vo.setPlanId(order.getPlanId());
        vo.setFollowStatus(order.getFollowStatus());
        vo.setFollowStartedAt(order.getFollowStartedAt());
        vo.setFollowClosedAt(order.getFollowClosedAt());
        vo.setFollowResult(order.getFollowResult());
        vo.setFollowStartedBy(order.getFollowStartedBy());
        vo.setFollowClosedBy(order.getFollowClosedBy());
        vo.setCreateTime(order.getCreateTime());
        vo.setUpdateTime(order.getUpdateTime());
    }

    private String normalizeAndValidateSlot(String rawSlot) {
        String normalized = rawSlot.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SLOTS.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约时段取值非法");
        }
        return normalized;
    }

    private String generateUniqueOrderNo() {
        for (int i = 0; i < MAX_ORDER_NO_RETRIES; i++) {
            int rand = ThreadLocalRandom.current().nextInt(10000);
            String candidate = "ORD" + LocalDateTime.now().format(ORDER_NO_FMT) + String.format("%04d", rand);
            if (serviceOrderMapper.countAllByOrderNo(candidate) == 0) {
                return candidate;
            }
        }
        return "ORD" + LocalDateTime.now().format(ORDER_NO_FMT)
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        return SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
    }

    private String translateCategory(String category) {
        if (category == null) {
            return "-";
        }
        return switch (category) {
            case "MEAL" -> "助餐服务";
            case "CLEANING" -> "居家保洁";
            case "BATH" -> "上门助浴";
            case "ESCORT" -> "就医陪诊";
            case "REHAB" -> "康复陪伴";
            case "COMPANION" -> "关怀陪伴";
            default -> category;
        };
    }

    private String translateSlot(String slot) {
        if (slot == null) {
            return "";
        }
        return switch (slot) {
            case "MORNING" -> "上午班 (08:00-12:00)";
            case "AFTERNOON" -> "下午班 (13:30-17:30)";
            case "EVENING" -> "晚间班 (18:00-21:00)";
            default -> slot;
        };
    }

    private String translateOrderStatus(String orderStatus) {
        if (orderStatus == null) {
            return "";
        }
        try {
            return OrderStatus.valueOf(orderStatus).getLabel();
        } catch (IllegalArgumentException ex) {
            return orderStatus;
        }
    }
}
