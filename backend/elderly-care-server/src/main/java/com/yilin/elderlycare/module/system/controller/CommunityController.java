package com.yilin.elderlycare.module.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.system.dto.CommunityVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * 社区基础信息接口
 */
@Tag(name = "社区信息", description = "社区基础信息下拉查询接口")
@RestController
@RequestMapping("/api/v1/system/communities")
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityInfoMapper communityInfoMapper;

    @Operation(summary = "获取全部启用社区列表")
    @GetMapping
    public Result<List<CommunityVO>> listEnabledCommunities(@AuthenticationPrincipal LoginUser loginUser) {
        boolean isManager = SecurityScopeUtils.isAdmin(loginUser) || SecurityScopeUtils.isDispatcher(loginUser);
        Long userCommunityId = loginUser != null ? loginUser.getCommunityId() : null;
        List<CommunityVO> communities = communityInfoMapper.selectList(
                        new LambdaQueryWrapper<CommunityInfo>()
                                .eq(CommunityInfo::getStatus, 1)
                                .orderByAsc(CommunityInfo::getId))
                .stream()
                .map(c -> toVO(c, isManager || (userCommunityId != null && Objects.equals(c.getId(), userCommunityId))))
                .toList();
        return Result.success(communities);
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
