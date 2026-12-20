package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.auth.dto.PublicCommunityContactVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.system.dto.CommunityCreateRequest;
import com.yilin.elderlycare.module.system.dto.CommunityVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUserCommunity;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserCommunityMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 社区管理服务：支持按角色范围查询启用社区及区域管理员自主新增并绑定社区
 */
@Service
@RequiredArgsConstructor
public class CommunityService {

    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserCommunityMapper sysUserCommunityMapper;
    private final ElderProfileMapper elderProfileMapper;

    public List<CommunityVO> listEnabledCommunities(LoginUser loginUser) {
        boolean isAreaAdmin = SecurityScopeUtils.isAreaAdmin(loginUser);
        boolean isDispatcher = SecurityScopeUtils.isDispatcher(loginUser);
        boolean isManager = isAreaAdmin || isDispatcher;
        Long userCommunityId = loginUser != null ? loginUser.getCommunityId() : null;

        LambdaQueryWrapper<CommunityInfo> wrapper = new LambdaQueryWrapper<CommunityInfo>()
                .eq(CommunityInfo::getStatus, 1)
                .orderByAsc(CommunityInfo::getId);
        if (isAreaAdmin) {
            List<Long> boundIds = SecurityScopeUtils.visibleCommunityIds(loginUser);
            if (boundIds.isEmpty()) {
                return Collections.emptyList();
            }
            wrapper.in(CommunityInfo::getId, boundIds);
        } else if (isDispatcher) {
            // DISPATCHER 仅可见自己所属社区，隔离跨社区名称与值班联系人
            if (userCommunityId == null) {
                return Collections.emptyList();
            }
            wrapper.eq(CommunityInfo::getId, userCommunityId);
        }

        // 家属用户需能看到已审核绑定老人所属社区的值班联系人（支持跨社区应急求助回执）
        Set<Long> boundElderCommunityIds = new HashSet<>();
        if (loginUser != null && SecurityScopeUtils.hasRole(loginUser, RoleCode.FAMILY)
                && loginUser.getUserId() != null) {
            List<Long> elderIds = elderProfileMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (!elderIds.isEmpty()) {
                boundElderCommunityIds.addAll(
                        elderProfileMapper.selectList(
                                        new LambdaQueryWrapper<ElderProfile>()
                                                .select(ElderProfile::getCommunityId)
                                                .in(ElderProfile::getId, elderIds))
                                .stream()
                                .map(ElderProfile::getCommunityId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet()));
            }
        }

        return communityInfoMapper.selectList(wrapper)
                .stream()
                .map(c -> toVO(c, isManager
                        || (userCommunityId != null && Objects.equals(c.getId(), userCommunityId))
                        || boundElderCommunityIds.contains(c.getId())))
                .toList();
    }

    /**
     * 区域管理员新建社区并自动绑定到名下（同事务写入 community_info 与 sys_user_community）
     */
    @Transactional(rollbackFor = Exception.class)
    public CommunityVO createCommunity(LoginUser loginUser, CommunityCreateRequest request) {
        if (loginUser == null || !SecurityScopeUtils.isAreaAdmin(loginUser)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅区域管理员可新建社区");
        }
        String communityName = request.getCommunityName().trim();
        if (communityName.length() < 2 || communityName.length() > 50) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "社区名称长度需在2到50个字符之间");
        }

        Long exists = communityInfoMapper.selectCount(
                new LambdaQueryWrapper<CommunityInfo>().eq(CommunityInfo::getCommunityName, communityName));
        if (exists != null && exists > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "社区名称已存在");
        }

        CommunityInfo entity = new CommunityInfo();
        entity.setCommunityCode("COMM_" + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT));
        entity.setCommunityName(communityName);
        entity.setProvince(trimOrEmpty(request.getProvince()));
        entity.setCity(trimOrEmpty(request.getCity()));
        entity.setDistrict(trimOrEmpty(request.getDistrict()));
        entity.setAddress(trimOrEmpty(request.getAddress()));
        entity.setContactName(StringUtils.hasText(request.getContactName())
                ? request.getContactName().trim()
                : trimOrEmpty(loginUser.getRealName()));
        entity.setContactPhone(trimOrEmpty(request.getContactPhone()));
        entity.setStatus(1);
        entity.setRemark(StringUtils.hasText(request.getRemark()) ? request.getRemark().trim() : null);

        try {
            communityInfoMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "社区名称或编码已存在");
        }

        SysUserCommunity binding = new SysUserCommunity();
        binding.setUserId(loginUser.getUserId());
        binding.setCommunityId(entity.getId());
        sysUserCommunityMapper.insert(binding);

        return toVO(entity, true);
    }

    /**
     * 公开只读社区服务台联系方式列表（供未登录状态移动端“忘记密码/联系社区”弹窗展示可拨号码）
     */
    public List<PublicCommunityContactVO> listPublicCommunityContacts() {
        return communityInfoMapper.selectList(
                        new LambdaQueryWrapper<CommunityInfo>()
                                .eq(CommunityInfo::getStatus, 1)
                                .orderByAsc(CommunityInfo::getId))
                .stream()
                .filter(c -> StringUtils.hasText(c.getContactPhone()))
                .map(c -> PublicCommunityContactVO.builder()
                        .id(c.getId())
                        .communityName(c.getCommunityName())
                        .contactName(StringUtils.hasText(c.getContactName()) ? c.getContactName() : "社区服务台")
                        .contactPhone(c.getContactPhone().trim())
                        .build())
                .toList();
    }

    private String trimOrEmpty(String value) {
        return StringUtils.hasText(value) ? value.trim() : "";
    }

    private CommunityVO toVO(CommunityInfo entity, boolean includeContact) {
        CommunityVO vo = new CommunityVO();
        vo.setId(entity.getId());
        vo.setCommunityCode(entity.getCommunityCode());
        vo.setCommunityName(entity.getCommunityName());
        vo.setProvince(entity.getProvince());
        vo.setCity(entity.getCity());
        vo.setDistrict(entity.getDistrict());
        vo.setAddress(entity.getAddress());
        vo.setContactName(includeContact ? entity.getContactName() : null);
        vo.setContactPhone(includeContact ? entity.getContactPhone() : null);
        vo.setStatus(entity.getStatus());
        vo.setRemark(entity.getRemark());
        return vo;
    }
}
