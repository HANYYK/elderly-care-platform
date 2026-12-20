package com.yilin.elderlycare.module.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.staff.dto.StaffCreateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffQueryRequest;
import com.yilin.elderlycare.module.staff.dto.StaffSkillItemRequest;
import com.yilin.elderlycare.module.staff.dto.StaffSkillReplaceRequest;
import com.yilin.elderlycare.module.staff.dto.StaffSkillVO;
import com.yilin.elderlycare.module.staff.dto.StaffUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffVO;
import com.yilin.elderlycare.module.staff.entity.ServiceSkill;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.entity.StaffSkillRel;
import com.yilin.elderlycare.module.staff.mapper.ServiceSkillMapper;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffSkillRelMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 社区服务人员与技能关联业务服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StaffService {

    private static final Set<String> VALID_SERVICE_STATUS = Set.of("ACTIVE", "LEAVE", "INACTIVE");
    private static final int MAX_STAFF_CODE_RETRIES = 3;

    private final ServiceStaffMapper serviceStaffMapper;
    private final ServiceSkillMapper serviceSkillMapper;
    private final StaffSkillRelMapper staffSkillRelMapper;
    private final StaffScheduleMapper staffScheduleMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserMapper sysUserMapper;

    public PageResult<StaffVO> pageStaff(StaffQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ServiceStaff> wrapper = new LambdaQueryWrapper<>();
        boolean isManager = isAreaAdmin(loginUser) || hasRole(loginUser, RoleCode.DISPATCHER);
        if (isAreaAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                wrapper.eq(ServiceStaff::getCommunityId, query.getCommunityId());
            } else {
                SecurityScopeUtils.applyCommunityScope(wrapper, loginUser, ServiceStaff::getCommunityId);
            }
        } else if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            // DISPATCHER 强制锁定本社区数据，不信任前端传入的 communityId
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            wrapper.eq(ServiceStaff::getCommunityId, staffCommunityId);
        } else if (hasRole(loginUser, RoleCode.WORKER)) {
            // WORKER 仅可查询本人绑定的服务人员档案，忽略 communityId 等探测参数
            wrapper.eq(ServiceStaff::getUserId, loginUser.getUserId());
        } else {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查询服务人员档案");
        }

        if (isManager) {
            if (StringUtils.hasText(query.getKeyword())) {
                String kw = query.getKeyword().trim();
                wrapper.and(w -> w.like(ServiceStaff::getStaffName, kw)
                        .or().like(ServiceStaff::getStaffCode, kw)
                        .or().like(ServiceStaff::getPhone, kw)
                        .or().like(ServiceStaff::getJobTitle, kw));
            }
            if (StringUtils.hasText(query.getServiceStatus())) {
                wrapper.eq(ServiceStaff::getServiceStatus, query.getServiceStatus().trim());
            }
            if (StringUtils.hasText(query.getSkillCode())) {
                List<Long> matchedIds = serviceStaffMapper.selectStaffIdsBySkillCode(query.getSkillCode().trim());
                if (matchedIds.isEmpty()) {
                    return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
                }
                wrapper.in(ServiceStaff::getId, matchedIds);
            }
        }
        wrapper.orderByDesc(ServiceStaff::getId);

        Page<ServiceStaff> page = serviceStaffMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<ServiceStaff> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        List<Long> staffIds = records.stream().map(ServiceStaff::getId).toList();
        Map<Long, String> communityMap = loadCommunityNameMap();
        Map<Long, List<StaffSkillVO>> skillMap = staffSkillRelMapper.selectSkillsByStaffIds(staffIds).stream()
                .collect(Collectors.groupingBy(StaffSkillVO::getStaffId));

        List<StaffVO> voList = records.stream()
                .map(staff -> toVO(staff, communityMap, skillMap.getOrDefault(staff.getId(), Collections.emptyList())))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    public StaffVO getStaffDetail(Long id, LoginUser loginUser) {
        ServiceStaff staff = findAndCheckReadAccess(id, loginUser);
        Map<Long, String> communityMap = loadCommunityNameMap();
        List<StaffSkillVO> skills = staffSkillRelMapper.selectSkillsByStaffId(id);
        return toVO(staff, communityMap, skills);
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public Long createStaff(StaffCreateRequest request, LoginUser loginUser) {
        Long targetCommunityId = resolveTargetCommunityId(request.getCommunityId(), loginUser);
        validateUserBinding(request.getUserId(), targetCommunityId);
        String serviceStatus = validateServiceStatus(request.getServiceStatus(), "ACTIVE");

        ServiceStaff entity = new ServiceStaff();
        entity.setUserId(request.getUserId());
        entity.setCommunityId(targetCommunityId);
        entity.setStaffName(request.getStaffName().trim());
        entity.setPhone(request.getPhone().trim());
        entity.setGender(request.getGender() != null ? request.getGender() : 2);
        entity.setJobTitle(StringUtils.hasText(request.getJobTitle()) ? request.getJobTitle().trim() : "社区养老护理员");
        entity.setWorkYears(request.getWorkYears() != null ? request.getWorkYears() : 1);
        // 综合评分严格由系统初始化，忽略外部传入值
        entity.setAvgRating(new BigDecimal("5.00"));
        entity.setServiceStatus(serviceStatus);

        String staffPrefix = String.format("ST%03d", targetCommunityId);
        int baseSeq = resolveNextStaffSeq(staffPrefix);
        for (int attempt = 1; attempt <= MAX_STAFF_CODE_RETRIES; attempt++) {
            entity.setStaffCode(staffPrefix + String.format("%03d", baseSeq + attempt - 1));
            try {
                serviceStaffMapper.insert(entity);
                return entity.getId();
            } catch (DuplicateKeyException ex) {
                String msg = ex.getMessage();
                if ((msg != null && msg.contains("uk_staff_user_id")) || attempt == MAX_STAFF_CODE_RETRIES) {
                    throw translateDuplicateException(ex);
                }
            }
        }
        throw new BusinessException(ResultCode.CONFLICT, "服务人员创建失败，请重试");
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void updateStaff(Long id, StaffUpdateRequest request, LoginUser loginUser) {
        ServiceStaff existing = findAndCheckCommunityAccess(id, loginUser);
        Long nextCommunityId = existing.getCommunityId();
        boolean communityChanged = false;
        LocalDate today = LocalDate.now();
        if (request.getCommunityId() != null && !Objects.equals(request.getCommunityId(), existing.getCommunityId())) {
            if (!isAreaAdmin(loginUser)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权跨社区迁移服务人员");
            }
            validateCommunityExists(request.getCommunityId());
            SecurityScopeUtils.assertCommunityAllowed(loginUser, request.getCommunityId());
            long pendingDispatchCount = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getStaffId, id)
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT"));
            if (pendingDispatchCount > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该人员仍有待接单派单，暂不允许跨社区调岗");
            }
            if (orderDispatchMapper.countActiveAcceptedDispatchesByStaffId(id) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该人员仍有进行中的服务订单，暂不允许跨社区调岗");
            }
            if (staffScheduleMapper.countFutureBookedSchedules(id, today) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该人员仍有已占单的未来排班，暂不允许跨社区调岗");
            }
            nextCommunityId = request.getCommunityId();
            communityChanged = true;
        }

        // 显式清空时解绑；未传 userId 且未声明清空时保留原绑定，避免误解绑
        Long targetUserId;
        if (request.getUserId() != null) {
            targetUserId = request.getUserId();
        } else if (Boolean.TRUE.equals(request.getClearUserId())) {
            targetUserId = null;
        } else {
            targetUserId = existing.getUserId();
        }
        boolean userChanged = !Objects.equals(targetUserId, existing.getUserId());
        if (targetUserId != null) {
            if (communityChanged && !userChanged) {
                validatePureWorkerUser(targetUserId);
            } else {
                validateUserBinding(targetUserId, nextCommunityId);
            }
        }

        String serviceStatus = validateServiceStatus(request.getServiceStatus(), existing.getServiceStatus());
        if ("INACTIVE".equals(serviceStatus) && !"INACTIVE".equals(existing.getServiceStatus())) {
            long pendingAccept = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getStaffId, id)
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT"));
            if (pendingAccept > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该服务人员尚有待接单任务，请先处理后再设为离岗");
            }
        }

        LambdaUpdateWrapper<ServiceStaff> updateWrapper = new LambdaUpdateWrapper<ServiceStaff>()
                .eq(ServiceStaff::getId, id)
                .set(ServiceStaff::getUserId, targetUserId)
                .set(ServiceStaff::getCommunityId, nextCommunityId)
                .set(ServiceStaff::getStaffName, request.getStaffName().trim())
                .set(ServiceStaff::getPhone, request.getPhone().trim())
                .set(request.getGender() != null, ServiceStaff::getGender, request.getGender())
                .set(StringUtils.hasText(request.getJobTitle()), ServiceStaff::getJobTitle,
                        request.getJobTitle() != null ? request.getJobTitle().trim() : null)
                .set(request.getWorkYears() != null, ServiceStaff::getWorkYears, request.getWorkYears())
                .set(ServiceStaff::getServiceStatus, serviceStatus)
                .set(ServiceStaff::getUpdateTime, LocalDateTime.now());

        try {
            serviceStaffMapper.update(null, updateWrapper);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }

        if (communityChanged) {
            staffScheduleMapper.updateFutureSchedulesCommunity(id, nextCommunityId, today);
            if (targetUserId != null) {
                SysUser boundUser = sysUserMapper.selectById(targetUserId);
                if (boundUser != null) {
                    int nextVersion = (boundUser.getTokenVersion() != null ? boundUser.getTokenVersion() : 0) + 1;
                    sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                            .eq(SysUser::getId, targetUserId)
                            .set(SysUser::getCommunityId, nextCommunityId)
                            .set(SysUser::getTokenVersion, nextVersion)
                            .set(SysUser::getUpdateTime, LocalDateTime.now()));
                }
            }
        }
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void updateStaffStatus(Long id, String serviceStatus, LoginUser loginUser) {
        ServiceStaff existing = findAndCheckCommunityAccess(id, loginUser);
        String validStatus = validateServiceStatus(serviceStatus, null);
        if ("INACTIVE".equals(validStatus)) {
            long pendingAccept = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getStaffId, id)
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT"));
            if (pendingAccept > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该服务人员尚有待接单任务，请先处理后再设为离岗");
            }
        } else if ("LEAVE".equals(validStatus)) {
            long pendingAccept = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getStaffId, id)
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT"));
            if (pendingAccept > 0) {
                log.warn("服务人员 staffId={} 存在 {} 笔待接单任务时切换为休假状态", id, pendingAccept);
            }
        }
        existing.setServiceStatus(validStatus);
        serviceStaffMapper.updateById(existing);
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public List<StaffSkillVO> replaceStaffSkills(Long id, StaffSkillReplaceRequest request, LoginUser loginUser) {
        findAndCheckCommunityAccess(id, loginUser);

        // 按 skillId 去重保持前端传入顺序，certLevel 为空默认 STANDARD
        Map<Long, String> dedupedSkills = new LinkedHashMap<>();
        for (StaffSkillItemRequest item : request.getSkills()) {
            String certLevel = StringUtils.hasText(item.getCertLevel()) ? item.getCertLevel().trim() : "STANDARD";
            dedupedSkills.putIfAbsent(item.getSkillId(), certLevel);
        }

        if (!dedupedSkills.isEmpty()) {
            List<ServiceSkill> enabledSkills = serviceSkillMapper.selectList(
                    new LambdaQueryWrapper<ServiceSkill>()
                            .in(ServiceSkill::getId, dedupedSkills.keySet())
                            .eq(ServiceSkill::getStatus, 1));
            if (enabledSkills.size() != dedupedSkills.size()) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "存在不存在或已停用的技能标签");
            }
        }

        staffSkillRelMapper.delete(new LambdaQueryWrapper<StaffSkillRel>().eq(StaffSkillRel::getStaffId, id));

        LocalDateTime now = LocalDateTime.now();
        for (Map.Entry<Long, String> entry : dedupedSkills.entrySet()) {
            StaffSkillRel rel = new StaffSkillRel();
            rel.setStaffId(id);
            rel.setSkillId(entry.getKey());
            rel.setCertLevel(entry.getValue());
            rel.setCreateTime(now);
            staffSkillRelMapper.insert(rel);
        }

        return staffSkillRelMapper.selectSkillsByStaffId(id);
    }

    private ServiceStaff findAndCheckReadAccess(Long id, LoginUser loginUser) {
        ServiceStaff staff = serviceStaffMapper.selectById(id);
        if (staff == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务人员档案不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, staff.getCommunityId());
            return staff;
        }
        if (hasRole(loginUser, RoleCode.DISPATCHER)) {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(staff.getCommunityId(), staffCommunityId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问其他社区服务人员");
            }
            return staff;
        }
        if (hasRole(loginUser, RoleCode.WORKER)) {
            if (!Objects.equals(staff.getUserId(), loginUser.getUserId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他服务人员档案");
            }
            return staff;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权查看服务人员档案");
    }

    private ServiceStaff findAndCheckCommunityAccess(Long id, LoginUser loginUser) {
        ServiceStaff staff = serviceStaffMapper.selectById(id);
        if (staff == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务人员档案不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, staff.getCommunityId());
            return staff;
        }
        if (!hasRole(loginUser, RoleCode.DISPATCHER)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问或修改服务人员档案");
        }
        Long staffCommunityId = requireStaffCommunityId(loginUser);
        if (!Objects.equals(staff.getCommunityId(), staffCommunityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问或修改其他社区服务人员");
        }
        return staff;
    }

    private Long resolveTargetCommunityId(Long requestedCommunityId, LoginUser loginUser) {
        if (isAreaAdmin(loginUser)) {
            if (requestedCommunityId == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "管理员新增服务人员必须选择所属社区");
            }
            validateCommunityExists(requestedCommunityId);
            SecurityScopeUtils.assertCommunityAllowed(loginUser, requestedCommunityId);
            return requestedCommunityId;
        }
        Long staffCommunityId = requireStaffCommunityId(loginUser);
        if (requestedCommunityId != null && !Objects.equals(requestedCommunityId, staffCommunityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权为其他社区新增服务人员");
        }
        return staffCommunityId;
    }

    private void validateCommunityExists(Long communityId) {
        if (communityInfoMapper.selectById(communityId) == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "所选社区不存在");
        }
    }

    private void validateUserBinding(Long userId, Long targetCommunityId) {
        if (userId == null) {
            return;
        }
        SysUser user = validatePureWorkerUser(userId);
        if (!Objects.equals(user.getCommunityId(), targetCommunityId)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关联登录账号所属社区与服务人员不一致");
        }
    }

    private SysUser validatePureWorkerUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关联登录账号不存在");
        }
        List<String> roleCodes = sysUserMapper.selectRoleCodesByUserId(userId);
        boolean isWorker = roleCodes.contains(RoleCode.WORKER);
        boolean isPrivileged = roleCodes.contains(RoleCode.AREA_ADMIN) || roleCodes.contains(RoleCode.DISPATCHER);
        if (!isWorker || isPrivileged) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "仅允许绑定纯粹的 WORKER 角色登录账号");
        }
        return user;
    }

    private String validateServiceStatus(String rawStatus, String fallback) {
        if (!StringUtils.hasText(rawStatus)) {
            if (fallback != null) {
                return fallback;
            }
            throw new BusinessException(ResultCode.BAD_REQUEST, "在岗状态不能为空");
        }
        String normalized = rawStatus.trim();
        if (!VALID_SERVICE_STATUS.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "在岗状态取值非法");
        }
        return normalized;
    }

    private int resolveNextStaffSeq(String prefix) {
        List<String> existingCodes = serviceStaffMapper.selectCodesByPrefix(prefix);
        int maxSeq = 0;
        for (String code : existingCodes) {
            if (code != null && code.length() > prefix.length()) {
                try {
                    int seq = Integer.parseInt(code.substring(prefix.length()));
                    if (seq > maxSeq) {
                        maxSeq = seq;
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略非标准流水后缀
                }
            }
        }
        return maxSeq + 1;
    }

    private BusinessException translateDuplicateException(DuplicateKeyException ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("uk_staff_user_id")) {
            return new BusinessException(ResultCode.CONFLICT, "该登录账号已关联其他服务人员");
        }
        return new BusinessException(ResultCode.CONFLICT, "服务人员工号已存在");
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

    private Map<Long, String> loadCommunityNameMap() {
        return communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
    }

    private StaffVO toVO(ServiceStaff entity, Map<Long, String> communityMap, List<StaffSkillVO> skills) {
        StaffVO vo = new StaffVO();
        vo.setId(entity.getId());
        vo.setUserId(entity.getUserId());
        vo.setCommunityId(entity.getCommunityId());
        vo.setCommunityName(communityMap.getOrDefault(entity.getCommunityId(), "-"));
        vo.setStaffCode(entity.getStaffCode());
        vo.setStaffName(entity.getStaffName());
        vo.setPhone(entity.getPhone());
        vo.setGender(entity.getGender());
        vo.setJobTitle(entity.getJobTitle());
        vo.setWorkYears(entity.getWorkYears());
        vo.setAvgRating(entity.getAvgRating());
        vo.setServiceStatus(entity.getServiceStatus());
        vo.setSkills(skills != null ? skills : Collections.emptyList());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
