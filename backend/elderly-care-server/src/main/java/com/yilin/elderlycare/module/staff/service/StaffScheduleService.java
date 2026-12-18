package com.yilin.elderlycare.module.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleBatchRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleBatchResponse;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleCreateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleQueryRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleVO;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.entity.StaffSchedule;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 服务人员排班业务服务（本次仅维护排班容量与状态，不涉及派单占单变更）
 */
@Service
@RequiredArgsConstructor
public class StaffScheduleService {

    private static final int MAX_DATE_RANGE_DAYS = 31;
    private static final Set<String> VALID_SHIFT_SLOTS = Set.of("MORNING", "AFTERNOON", "EVENING");
    private static final Set<String> VALID_SCHEDULE_STATUS = Set.of("AVAILABLE", "FULL", "OFF");

    private final StaffScheduleMapper staffScheduleMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final CommunityInfoMapper communityInfoMapper;

    public PageResult<StaffScheduleVO> pageSchedules(StaffScheduleQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(500L, Math.max(1L, query.getPageSize()));

        if (query.getWorkDateFrom() != null && query.getWorkDateTo() != null) {
            validateDateRange(query.getWorkDateFrom(), query.getWorkDateTo());
        }

        LambdaQueryWrapper<StaffSchedule> wrapper = new LambdaQueryWrapper<>();
        if (isAreaAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                wrapper.eq(StaffSchedule::getCommunityId, query.getCommunityId());
            } else {
                SecurityScopeUtils.applyCommunityScope(wrapper, loginUser, StaffSchedule::getCommunityId);
            }
            if (query.getStaffId() != null) {
                wrapper.eq(StaffSchedule::getStaffId, query.getStaffId());
            }
        } else if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            // DISPATCHER 强制锁定本社区数据范围
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            wrapper.eq(StaffSchedule::getCommunityId, staffCommunityId);
            if (query.getStaffId() != null) {
                wrapper.eq(StaffSchedule::getStaffId, query.getStaffId());
            }
        } else if (hasRole(loginUser, RoleCode.WORKER)) {
            // WORKER 仅可查看本人排班，忽略前端传入的 staffId / communityId
            ServiceStaff selfStaff = serviceStaffMapper.selectOne(
                    new LambdaQueryWrapper<ServiceStaff>()
                            .eq(ServiceStaff::getUserId, loginUser.getUserId())
                            .last("LIMIT 1"));
            if (selfStaff == null) {
                return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
            }
            wrapper.eq(StaffSchedule::getStaffId, selfStaff.getId());
        } else {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看人员排班");
        }
        if (query.getWorkDateFrom() != null) {
            wrapper.ge(StaffSchedule::getWorkDate, query.getWorkDateFrom());
        }
        if (query.getWorkDateTo() != null) {
            wrapper.le(StaffSchedule::getWorkDate, query.getWorkDateTo());
        }
        if (StringUtils.hasText(query.getShiftSlot())) {
            wrapper.eq(StaffSchedule::getShiftSlot, validateShiftSlot(query.getShiftSlot()));
        }
        if (StringUtils.hasText(query.getScheduleStatus())) {
            wrapper.eq(StaffSchedule::getScheduleStatus, validateScheduleStatus(query.getScheduleStatus()));
        }
        wrapper.orderByAsc(StaffSchedule::getWorkDate).orderByAsc(StaffSchedule::getId);

        Page<StaffSchedule> page = staffScheduleMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<StaffSchedule> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        List<Long> staffIds = records.stream().map(StaffSchedule::getStaffId).distinct().toList();
        Map<Long, ServiceStaff> staffMap = serviceStaffMapper.selectBatchIds(staffIds).stream()
                .collect(Collectors.toMap(ServiceStaff::getId, s -> s, (a, b) -> a));
        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));

        List<StaffScheduleVO> voList = records.stream()
                .map(item -> toVO(item, staffMap.get(item.getStaffId()), communityMap))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public Long createSchedule(StaffScheduleCreateRequest request, LoginUser loginUser) {
        String shiftSlot = validateShiftSlot(request.getShiftSlot());
        ServiceStaff staff = findAndCheckStaffAccess(request.getStaffId(), loginUser);
        if (request.getWorkDate().isBefore(LocalDate.now())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排班日期不能早于今天");
        }
        if (!"ACTIVE".equals(staff.getServiceStatus())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "仅在岗（ACTIVE）服务人员可新增排班");
        }
        int maxOrders = request.getMaxOrders() != null ? request.getMaxOrders() : 2;

        StaffSchedule existing = staffScheduleMapper.selectAnyByUniqueKey(
                staff.getId(), request.getWorkDate(), shiftSlot);
        if (existing != null) {
            if (Integer.valueOf(0).equals(existing.getDeleted())) {
                throw new BusinessException(ResultCode.CONFLICT, "该人员在该日期班次已存在排班");
            }
            // 原位恢复曾被逻辑删除的空闲排班，避免触发唯一键 uk_staff_date_slot 冲突
            staffScheduleMapper.restoreDeletedSchedule(existing.getId(), staff.getCommunityId(), maxOrders);
            return existing.getId();
        }

        StaffSchedule entity = new StaffSchedule();
        entity.setStaffId(staff.getId());
        entity.setCommunityId(staff.getCommunityId());
        entity.setWorkDate(request.getWorkDate());
        entity.setShiftSlot(shiftSlot);
        entity.setMaxOrders(maxOrders);
        entity.setBookedOrders(0);
        entity.setScheduleStatus("AVAILABLE");
        entity.setVersion(0);

        try {
            staffScheduleMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "该人员在该日期班次已存在排班");
        }
        return entity.getId();
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void updateSchedule(Long id, StaffScheduleUpdateRequest request, LoginUser loginUser) {
        StaffSchedule existing = findAndCheckScheduleAccess(id, loginUser);
        String nextStatus = validateScheduleStatus(request.getScheduleStatus());
        int maxOrders = request.getMaxOrders();
        int booked = existing.getBookedOrders() != null ? existing.getBookedOrders() : 0;

        if (maxOrders < booked) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "最大接单数不能小于当前已占单数(" + booked + ")");
        }
        if (booked >= maxOrders && "AVAILABLE".equals(nextStatus)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "当前班次已约满，状态不能设为可预约");
        }
        if (booked < maxOrders && "FULL".equals(nextStatus)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "当前班次尚未约满，不能手动设为已约满");
        }

        // 严格只更新 maxOrders 与 scheduleStatus，绝不修改 bookedOrders
        existing.setMaxOrders(maxOrders);
        existing.setScheduleStatus(nextStatus);

        int rows = staffScheduleMapper.updateById(existing);
        if (rows == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "排班记录已被并发修改，请刷新后重试");
        }
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void deleteSchedule(Long id, LoginUser loginUser) {
        StaffSchedule existing = findAndCheckScheduleAccess(id, loginUser);
        if (existing.getBookedOrders() != null && existing.getBookedOrders() > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该班次已被占用，无法删除");
        }
        int deletedRows = staffScheduleMapper.softDeleteIfIdleAtomically(id, existing.getVersion());
        if (deletedRows == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该班次状态已变更或已被占用，请刷新后重试");
        }
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public StaffScheduleBatchResponse batchCreateSchedules(StaffScheduleBatchRequest request, LoginUser loginUser) {
        validateDateRange(request.getDateFrom(), request.getDateTo());

        List<Long> uniqueStaffIds = new ArrayList<>(new LinkedHashSet<>(request.getStaffIds()));
        List<String> uniqueSlots = new ArrayList<>(new LinkedHashSet<>(
                request.getShiftSlots().stream().map(this::validateShiftSlot).toList()
        ));
        if (uniqueStaffIds.isEmpty() || uniqueSlots.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "服务人员与班次时段不能为空");
        }
        if (uniqueStaffIds.size() > 100) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "单次批量排班最多选择 100 名服务人员");
        }

        List<ServiceStaff> staffList = serviceStaffMapper.selectBatchIds(uniqueStaffIds);
        if (staffList.size() != uniqueStaffIds.size()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "存在不存在或已删除的服务人员");
        }
        Map<Long, ServiceStaff> staffMap = staffList.stream()
                .collect(Collectors.toMap(ServiceStaff::getId, s -> s));

        if (isAreaAdmin(loginUser)) {
            for (ServiceStaff staff : staffList) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, staff.getCommunityId());
            }
        } else {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            for (ServiceStaff staff : staffList) {
                if (!Objects.equals(staff.getCommunityId(), staffCommunityId)) {
                    throw new BusinessException(ResultCode.FORBIDDEN, "无权为其他社区服务人员批量排班");
                }
            }
        }
        if (request.getDateFrom().isBefore(LocalDate.now())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "批量排班开始日期不能早于今天");
        }
        for (ServiceStaff staff : staffList) {
            if (!"ACTIVE".equals(staff.getServiceStatus())) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "服务人员「" + staff.getStaffName() + "」当前非在岗状态，无法批量排班");
            }
        }

        List<StaffSchedule> existingList = staffScheduleMapper.selectAnyByStaffIdsAndDateRange(
                uniqueStaffIds, request.getDateFrom(), request.getDateTo());
        Map<String, StaffSchedule> existingMap = new LinkedHashMap<>();
        for (StaffSchedule item : existingList) {
            existingMap.put(buildCompositeKey(item.getStaffId(), item.getWorkDate(), item.getShiftSlot()), item);
        }

        int maxOrders = request.getMaxOrders() != null ? request.getMaxOrders() : 2;
        int totalRequested = 0;
        int createdCount = 0;
        int skippedCount = 0;

        for (Long staffId : uniqueStaffIds) {
            ServiceStaff staff = staffMap.get(staffId);
            for (LocalDate date = request.getDateFrom(); !date.isAfter(request.getDateTo()); date = date.plusDays(1)) {
                for (String slot : uniqueSlots) {
                    totalRequested++;
                    String key = buildCompositeKey(staffId, date, slot);
                    StaffSchedule existing = existingMap.get(key);
                    if (existing != null) {
                        if (Integer.valueOf(0).equals(existing.getDeleted())) {
                            skippedCount++;
                        } else {
                            staffScheduleMapper.restoreDeletedSchedule(
                                    existing.getId(), staff.getCommunityId(), maxOrders);
                            createdCount++;
                        }
                        continue;
                    }

                    StaffSchedule entity = new StaffSchedule();
                    entity.setStaffId(staffId);
                    entity.setCommunityId(staff.getCommunityId());
                    entity.setWorkDate(date);
                    entity.setShiftSlot(slot);
                    entity.setMaxOrders(maxOrders);
                    entity.setBookedOrders(0);
                    entity.setScheduleStatus("AVAILABLE");
                    entity.setVersion(0);
                    try {
                        staffScheduleMapper.insert(entity);
                        createdCount++;
                    } catch (DuplicateKeyException ex) {
                        skippedCount++;
                    }
                }
            }
        }

        return new StaffScheduleBatchResponse(totalRequested, createdCount, skippedCount);
    }

    private ServiceStaff findAndCheckStaffAccess(Long staffId, LoginUser loginUser) {
        ServiceStaff staff = serviceStaffMapper.selectById(staffId);
        if (staff == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务人员档案不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, staff.getCommunityId());
        } else {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(staff.getCommunityId(), staffCommunityId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权为其他社区服务人员编排排班");
            }
        }
        return staff;
    }

    private StaffSchedule findAndCheckScheduleAccess(Long id, LoginUser loginUser) {
        StaffSchedule schedule = staffScheduleMapper.selectById(id);
        if (schedule == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "排班记录不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, schedule.getCommunityId());
        } else {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(schedule.getCommunityId(), staffCommunityId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区排班记录");
            }
        }
        return schedule;
    }

    private void validateDateRange(LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom.isAfter(dateTo)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }
        long spanDays = ChronoUnit.DAYS.between(dateFrom, dateTo) + 1;
        if (spanDays > MAX_DATE_RANGE_DAYS) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排班日期范围不得超过31天");
        }
    }

    private String validateShiftSlot(String rawSlot) {
        if (!StringUtils.hasText(rawSlot)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "班次时段不能为空");
        }
        String normalized = rawSlot.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SHIFT_SLOTS.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "班次时段取值非法");
        }
        return normalized;
    }

    private String validateScheduleStatus(String rawStatus) {
        if (!StringUtils.hasText(rawStatus)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排班状态不能为空");
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_SCHEDULE_STATUS.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排班状态取值非法");
        }
        return normalized;
    }

    private String buildCompositeKey(Long staffId, LocalDate workDate, String shiftSlot) {
        return staffId + "|" + workDate + "|" + shiftSlot;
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

    private StaffScheduleVO toVO(StaffSchedule entity, ServiceStaff staff, Map<Long, String> communityMap) {
        StaffScheduleVO vo = new StaffScheduleVO();
        vo.setId(entity.getId());
        vo.setStaffId(entity.getStaffId());
        vo.setStaffCode(staff != null ? staff.getStaffCode() : "-");
        vo.setStaffName(staff != null ? staff.getStaffName() : "未知人员");
        vo.setJobTitle(staff != null ? staff.getJobTitle() : "-");
        vo.setCommunityId(entity.getCommunityId());
        vo.setCommunityName(communityMap.getOrDefault(entity.getCommunityId(), "-"));
        vo.setWorkDate(entity.getWorkDate());
        vo.setShiftSlot(entity.getShiftSlot());
        vo.setMaxOrders(entity.getMaxOrders());
        vo.setBookedOrders(entity.getBookedOrders());
        vo.setScheduleStatus(entity.getScheduleStatus());
        vo.setVersion(entity.getVersion());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
