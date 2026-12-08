package com.yilin.elderlycare.module.system.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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
    public Result<List<CommunityInfo>> listEnabledCommunities() {
        List<CommunityInfo> communities = communityInfoMapper.selectList(
                new LambdaQueryWrapper<CommunityInfo>()
                        .eq(CommunityInfo::getStatus, 1)
                        .orderByAsc(CommunityInfo::getId));
        return Result.success(communities);
    }
}
