package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.module.system.dto.BusinessDashboardVO;
import com.yilin.elderlycare.module.system.dto.DashboardOverviewVO;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.service.BusinessDashboardService;
import com.yilin.elderlycare.module.system.service.SystemDashboardService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 系统健康检查与运营看板接口
 */
@Tag(name = "系统健康与看板", description = "服务与数据库探活及运营看板聚合接口")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SystemDashboardController {

    private final JdbcTemplate jdbcTemplate;
    private final CommunityInfoMapper communityInfoMapper;
    private final SystemDashboardService systemDashboardService;
    private final BusinessDashboardService businessDashboardService;

    @Operation(summary = "服务与数据库连通健康检查")
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Integer dbCheck = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
        Long communityCount = communityInfoMapper.selectCount(null);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("application", "elderly-care-server");
        data.put("database", Integer.valueOf(1).equals(dbCheck) ? "UP" : "UNKNOWN");
        data.put("communityCount", communityCount);
        data.put("timestamp", LocalDateTime.now());
        return Result.success(data);
    }

    @Operation(summary = "获取区域管理员看板概览统计（限定绑定社区）")
    @PreAuthorize("hasRole('AREA_ADMIN')")
    @GetMapping("/dashboard/overview")
    public Result<DashboardOverviewVO> overview(@AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(systemDashboardService.getOverview(loginUser));
    }

    @Operation(summary = "获取养老业务运营看板聚合统计")
    @PreAuthorize("hasAuthority('dashboard:view')")
    @GetMapping("/dashboard/business")
    public Result<BusinessDashboardVO> business(@AuthenticationPrincipal LoginUser loginUser,
                                                @RequestParam(required = false) Long communityId) {
        return Result.success(businessDashboardService.getBusinessDashboard(loginUser, communityId));
    }
}
