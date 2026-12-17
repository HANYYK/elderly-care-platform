package com.yilin.elderlycare.module.serviceitem.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemCreateRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemQueryRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemStatusResponse;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemUpdateRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemVO;
import com.yilin.elderlycare.module.serviceitem.dto.SkillOptionVO;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 养老服务项目维护业务服务
 */
@Service
@RequiredArgsConstructor
public class ServiceItemService {

    private static final Set<String> VALID_CATEGORIES = Set.of(
            "MEAL", "CLEANING", "BATH", "ESCORT", "REHAB", "COMPANION"
    );
    private static final int MAX_ITEM_CODE_RETRIES = 3;

    private final ServiceItemMapper serviceItemMapper;
    private final CommunityInfoMapper communityInfoMapper;

    public PageResult<ServiceItemVO> pageItems(ServiceItemQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ServiceItem> wrapper = new LambdaQueryWrapper<>();
        if (isAreaAdmin(loginUser)) {
            List<Long> visibleIds = SecurityScopeUtils.visibleCommunityIds(loginUser);
            if (visibleIds.isEmpty()) {
                wrapper.apply("1 = 0");
            } else if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                wrapper.eq(ServiceItem::getCommunityId, query.getCommunityId());
            } else {
                wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                        .or().in(ServiceItem::getCommunityId, visibleIds));
            }
        } else {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                    .or().eq(ServiceItem::getCommunityId, staffCommunityId));
        }

        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(ServiceItem::getItemName, kw)
                    .or().like(ServiceItem::getItemCode, kw)
                    .or().like(ServiceItem::getDescription, kw));
        }
        if (StringUtils.hasText(query.getCategory())) {
            wrapper.eq(ServiceItem::getCategory, query.getCategory().trim());
        }
        if (query.getStatus() != null) {
            wrapper.eq(ServiceItem::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(ServiceItem::getId);

        Page<ServiceItem> page = serviceItemMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<ServiceItem> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
        Map<String, String> skillMap = serviceItemMapper.selectAllSkillOptions().stream()
                .collect(Collectors.toMap(SkillOptionVO::getSkillCode, SkillOptionVO::getSkillName, (a, b) -> a));

        List<ServiceItemVO> voList = records.stream()
                .map(item -> toVO(item, communityMap, skillMap))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    public List<SkillOptionVO> listEnabledSkills() {
        return serviceItemMapper.selectEnabledSkills();
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public Long createItem(ServiceItemCreateRequest request, LoginUser loginUser) {
        Long targetCommunityId = resolveCreateCommunityId(request.getCommunityId(), loginUser);
        String category = validateCategory(request.getCategory());
        String skillCode = validateSkillCode(request.getRequiredSkillCode());

        boolean manualCode = StringUtils.hasText(request.getItemCode());
        String itemCode = null;
        if (manualCode) {
            itemCode = request.getItemCode().trim();
            if (serviceItemMapper.countAllByItemCode(itemCode) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "服务项目编码已存在");
            }
        }

        ServiceItem entity = new ServiceItem();
        entity.setCommunityId(targetCommunityId);
        entity.setItemName(request.getItemName().trim());
        entity.setCategory(category);
        entity.setRequiredSkillCode(skillCode);
        entity.setDurationMinutes(request.getDurationMinutes());
        entity.setPrice(request.getPrice());
        entity.setSubsidyEligible(request.getSubsidyEligible() != null ? request.getSubsidyEligible() : 1);
        entity.setDescription(trimOrNull(request.getDescription()));
        entity.setStatus(request.getStatus() != null ? request.getStatus() : 1);

        int maxTries = manualCode ? 1 : MAX_ITEM_CODE_RETRIES;
        for (int attempt = 1; attempt <= maxTries; attempt++) {
            entity.setItemCode(manualCode ? itemCode : generateItemCode());
            try {
                serviceItemMapper.insert(entity);
                return entity.getId();
            } catch (DuplicateKeyException ex) {
                if (attempt == maxTries) {
                    throw new BusinessException(ResultCode.CONFLICT, "服务项目编码已存在");
                }
            }
        }
        throw new BusinessException(ResultCode.CONFLICT, "服务项目创建失败，请重试");
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void updateItem(Long id, ServiceItemUpdateRequest request, LoginUser loginUser) {
        ServiceItem existing = findAndCheckWritable(id, loginUser);
        String category = validateCategory(request.getCategory());
        String skillCode = validateSkillCode(request.getRequiredSkillCode());

        if (isAreaAdmin(loginUser)) {
            if (request.getCommunityId() != null) {
                validateCommunityExists(request.getCommunityId());
                SecurityScopeUtils.assertCommunityAllowed(loginUser, request.getCommunityId());
            } else if (SecurityScopeUtils.visibleCommunityIds(loginUser).isEmpty()) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该社区数据");
            }
            existing.setCommunityId(request.getCommunityId());
        } else if (request.getCommunityId() != null
                && !Objects.equals(request.getCommunityId(), existing.getCommunityId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
        }

        existing.setItemName(request.getItemName().trim());
        existing.setCategory(category);
        existing.setRequiredSkillCode(skillCode);
        existing.setDurationMinutes(request.getDurationMinutes());
        existing.setPrice(request.getPrice());
        if (request.getSubsidyEligible() != null) {
            existing.setSubsidyEligible(request.getSubsidyEligible());
        }
        existing.setDescription(trimOrNull(request.getDescription()));
        if (request.getStatus() != null) {
            existing.setStatus(request.getStatus());
        }

        serviceItemMapper.updateById(existing);
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public ServiceItemStatusResponse updateStatus(Long id, Integer status, LoginUser loginUser) {
        ServiceItem existing = findAndCheckWritable(id, loginUser);

        String warning = null;
        if (Integer.valueOf(0).equals(status)) {
            long pendingCount = serviceItemMapper.countPendingOrdersByItemId(id);
            if (pendingCount > 0) {
                warning = "该项目当前仍有 " + pendingCount + " 笔待审核或待派单订单，请及时跟进处理";
            }
        }

        ServiceItem update = new ServiceItem();
        update.setId(existing.getId());
        update.setStatus(status);
        serviceItemMapper.updateById(update);

        return new ServiceItemStatusResponse(existing.getId(), status, warning);
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void deleteItem(Long id, LoginUser loginUser) {
        findAndCheckWritable(id, loginUser);
        long activeCount = serviceItemMapper.countActiveOrdersByItemId(id);
        if (activeCount > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该项目仍关联未终结的服务订单，无法删除");
        }
        serviceItemMapper.deleteById(id);
    }

    private ServiceItem findAndCheckWritable(Long id, LoginUser loginUser) {
        ServiceItem entity = serviceItemMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "服务项目不存在");
        }
        if (isAreaAdmin(loginUser)) {
            if (entity.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, entity.getCommunityId());
            } else if (SecurityScopeUtils.visibleCommunityIds(loginUser).isEmpty()) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该社区数据");
            }
        } else {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            // DISPATCHER 不可修改通用项目（community_id 为空）或其他社区项目
            if (entity.getCommunityId() == null || !Objects.equals(entity.getCommunityId(), staffCommunityId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
            }
        }
        return entity;
    }

    private Long resolveCreateCommunityId(Long requestedCommunityId, LoginUser loginUser) {
        if (isAreaAdmin(loginUser)) {
            if (requestedCommunityId != null) {
                validateCommunityExists(requestedCommunityId);
                SecurityScopeUtils.assertCommunityAllowed(loginUser, requestedCommunityId);
            } else if (SecurityScopeUtils.visibleCommunityIds(loginUser).isEmpty()) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该社区数据");
            }
            return requestedCommunityId;
        }
        Long staffCommunityId = requireStaffCommunityId(loginUser);
        if (requestedCommunityId != null && !Objects.equals(requestedCommunityId, staffCommunityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
        }
        return staffCommunityId;
    }

    private void validateCommunityExists(Long communityId) {
        if (communityInfoMapper.selectById(communityId) == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "所选社区不存在");
        }
    }

    private String validateCategory(String rawCategory) {
        String cat = rawCategory.trim();
        if (!VALID_CATEGORIES.contains(cat)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "服务分类取值非法");
        }
        return cat;
    }

    private String validateSkillCode(String rawSkillCode) {
        if (!StringUtils.hasText(rawSkillCode)) {
            return null;
        }
        String code = rawSkillCode.trim();
        if (serviceItemMapper.countEnabledSkillByCode(code) == 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "所需技能标签不存在");
        }
        return code;
    }

    private String generateItemCode() {
        String maxCode = serviceItemMapper.selectMaxSeqCode();
        int nextSeq = 1;
        if (StringUtils.hasText(maxCode) && maxCode.length() > 2) {
            try {
                nextSeq = Integer.parseInt(maxCode.substring(2)) + 1;
            } catch (NumberFormatException ignored) {
                nextSeq = 1;
            }
        }
        return "SV" + String.format("%04d", nextSeq);
    }

    public List<ServiceItemVO> toVOList(List<ServiceItem> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
        Map<String, String> skillMap = serviceItemMapper.selectAllSkillOptions().stream()
                .collect(Collectors.toMap(SkillOptionVO::getSkillCode, SkillOptionVO::getSkillName, (a, b) -> a));
        return items.stream().map(item -> toVO(item, communityMap, skillMap)).toList();
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        return SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
    }

    private String trimOrNull(String val) {
        return StringUtils.hasText(val) ? val.trim() : null;
    }

    private ServiceItemVO toVO(ServiceItem item,
                             Map<Long, String> communityMap,
                             Map<String, String> skillMap) {
        ServiceItemVO vo = new ServiceItemVO();
        vo.setId(item.getId());
        vo.setCommunityId(item.getCommunityId());
        vo.setCommunityName(item.getCommunityId() == null
                ? "全平台通用"
                : communityMap.getOrDefault(item.getCommunityId(), "-"));
        vo.setItemCode(item.getItemCode());
        vo.setItemName(item.getItemName());
        vo.setCategory(item.getCategory());
        vo.setRequiredSkillCode(item.getRequiredSkillCode());
        vo.setSkillName(StringUtils.hasText(item.getRequiredSkillCode())
                ? skillMap.getOrDefault(item.getRequiredSkillCode(), item.getRequiredSkillCode())
                : null);
        vo.setDurationMinutes(item.getDurationMinutes());
        vo.setPrice(item.getPrice());
        vo.setSubsidyEligible(item.getSubsidyEligible());
        vo.setDescription(item.getDescription());
        vo.setStatus(item.getStatus());
        vo.setCreateTime(item.getCreateTime());
        vo.setUpdateTime(item.getUpdateTime());
        return vo;
    }
}
