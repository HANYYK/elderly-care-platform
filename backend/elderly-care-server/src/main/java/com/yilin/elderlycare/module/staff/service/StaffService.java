package com.yilin.elderlycare.module.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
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
import com.yilin.elderlycare.module.staff.mapper.StaffSkillRelMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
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
@Service
@RequiredArgsConstructor
public class StaffService {

    private static final Set<String> VALID_SERVICE_STATUS = Set.of("ACTIVE", "LEAVE", "INACTIVE");

    private final ServiceStaffMapper serviceStaffMapper;
    private final ServiceSkillMapper serviceSkillMapper;
    private final StaffSkillRelMapper staffSkillRelMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserMapper sysUserMapper;

    public PageResult<StaffVO> pageStaff(StaffQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ServiceStaff> wrapper = new LambdaQueryWrapper<>();
        boolean isManager = isAdmin(loginUser) || hasRole(loginUser, RoleCode.DISPATCHER);
        if (isAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                wrapper.eq(ServiceStaff::getCommunityId, query.getCommunityId());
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

    @Transactional(rollbackFor = Exception.class)
    public Long createStaff(StaffCreateRequest request, LoginUser loginUser) {
        Long targetCommunityId = resolveTargetCommunityId(request.getCommunityId(), loginUser);
        validateUserBinding(request.getUserId());
        String serviceStatus = validateServiceStatus(request.getServiceStatus(), "ACTIVE");

        String staffCode = generateStaffCode(targetCommunityId);
        ServiceStaff entity = new ServiceStaff();
        entity.setUserId(request.getUserId());
        entity.setCommunityId(targetCommunityId);
        entity.setStaffCode(staffCode);
        entity.setStaffName(request.getStaffName().trim());
        entity.setPhone(request.getPhone().trim());
        entity.setGender(request.getGender() != null ? request.getGender() : 2);
        entity.setJobTitle(StringUtils.hasText(request.getJobTitle()) ? request.getJobTitle().trim() : "社区养老护理员");
        entity.setWorkYears(request.getWorkYears() != null ? request.getWorkYears() : 1);
        // 综合评分严格由系统初始化，忽略外部传入值
        entity.setAvgRating(new BigDecimal("5.00"));
        entity.setServiceStatus(serviceStatus);

        try {
            serviceStaffMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }
        return entity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStaff(Long id, StaffUpdateRequest request, LoginUser loginUser) {
        ServiceStaff existing = findAndCheckCommunityAccess(id, loginUser);
        Long nextCommunityId = existing.getCommunityId();
        if (request.getCommunityId() != null && !Objects.equals(request.getCommunityId(), existing.getCommunityId())) {
            if (!isAdmin(loginUser)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权跨社区迁移服务人员");
            }
            validateCommunityExists(request.getCommunityId());
            nextCommunityId = request.getCommunityId();
        }
        validateUserBinding(request.getUserId());
        String serviceStatus = validateServiceStatus(request.getServiceStatus(), existing.getServiceStatus());

        existing.setUserId(request.getUserId());
        existing.setCommunityId(nextCommunityId);
        existing.setStaffName(request.getStaffName().trim());
        existing.setPhone(request.getPhone().trim());
        if (request.getGender() != null) {
            existing.setGender(request.getGender());
        }
        if (StringUtils.hasText(request.getJobTitle())) {
            existing.setJobTitle(request.getJobTitle().trim());
        }
        if (request.getWorkYears() != null) {
            existing.setWorkYears(request.getWorkYears());
        }
        existing.setServiceStatus(serviceStatus);
        // 不修改 staffCode 与 avgRating

        try {
            serviceStaffMapper.updateById(existing);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStaffStatus(Long id, String serviceStatus, LoginUser loginUser) {
        ServiceStaff existing = findAndCheckCommunityAccess(id, loginUser);
        String validStatus = validateServiceStatus(serviceStatus, null);
        existing.setServiceStatus(validStatus);
        serviceStaffMapper.updateById(existing);
    }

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
        if (isAdmin(loginUser)) {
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
        if (isAdmin(loginUser)) {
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
        if (isAdmin(loginUser)) {
            if (requestedCommunityId == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "管理员新增服务人员必须选择所属社区");
            }
            validateCommunityExists(requestedCommunityId);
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

    private void validateUserBinding(Long userId) {
        if (userId != null && sysUserMapper.selectById(userId) == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关联登录账号不存在");
        }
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

    private String generateStaffCode(Long communityId) {
        String prefix = String.format("ST%03d", communityId);
        String maxCode = serviceStaffMapper.selectMaxSeqCodeByPrefix(prefix);
        int nextSeq = 1;
        if (StringUtils.hasText(maxCode) && maxCode.length() > prefix.length()) {
            try {
                nextSeq = Integer.parseInt(maxCode.substring(prefix.length())) + 1;
            } catch (NumberFormatException ignored) {
                nextSeq = 1;
            }
        }
        return prefix + String.format("%03d", nextSeq);
    }

    private BusinessException translateDuplicateException(DuplicateKeyException ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("uk_staff_user_id")) {
            return new BusinessException(ResultCode.CONFLICT, "该登录账号已关联其他服务人员");
        }
        return new BusinessException(ResultCode.CONFLICT, "服务人员工号已存在");
    }

    private boolean isAdmin(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.ADMIN);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        if (loginUser == null || loginUser.getCommunityId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前工作人员未绑定所属社区");
        }
        return loginUser.getCommunityId();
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
