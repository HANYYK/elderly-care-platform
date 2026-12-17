package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.system.dto.CommunityCreateRequest;
import com.yilin.elderlycare.module.system.dto.CommunityVO;
import com.yilin.elderlycare.module.system.service.CommunityService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 社区基础信息接口
 */
@Tag(name = "社区信息", description = "社区基础信息查询与区域管理员新建接口")
@RestController
@RequestMapping("/api/v1/system/communities")
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityService communityService;

    @Operation(summary = "获取当前用户可见的启用社区列表")
    @GetMapping
    public Result<List<CommunityVO>> listEnabledCommunities(@AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(communityService.listEnabledCommunities(loginUser));
    }

    @Operation(summary = "区域管理员新建社区并自动绑定名下")
    @PreAuthorize("hasRole('AREA_ADMIN')")
    @OperationLog(module = "社区管理", action = "新建社区")
    @PostMapping
    public Result<CommunityVO> createCommunity(@AuthenticationPrincipal LoginUser loginUser,
                                               @Valid @RequestBody CommunityCreateRequest request) {
        return Result.success(communityService.createCommunity(loginUser, request));
    }
}
