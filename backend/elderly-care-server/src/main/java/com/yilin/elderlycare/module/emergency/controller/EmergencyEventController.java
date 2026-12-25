package com.yilin.elderlycare.module.emergency.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.emergency.dto.EmergencyEventVO;
import com.yilin.elderlycare.module.emergency.dto.EmergencyQueryRequest;
import com.yilin.elderlycare.module.emergency.dto.EmergencyReportRequest;
import com.yilin.elderlycare.module.emergency.dto.EmergencyResolveRequest;
import com.yilin.elderlycare.module.emergency.service.EmergencyEventService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 紧急事件上报与社区人工处置接口（审计要求严禁提供 DELETE 删除接口）
 */
@Tag(name = "紧急事件管理", description = "紧急求助上报、社区分页处置、受理与结案接口")
@RestController
@RequestMapping("/api/v1/emergencies")
@RequiredArgsConstructor
public class EmergencyEventController {

    private final EmergencyEventService emergencyEventService;

    @PreAuthorize("hasAuthority('emergency:report')")
    @GetMapping("/mine")
    public Result<java.util.List<EmergencyEventVO>> mine(@org.springframework.web.bind.annotation.RequestParam Long elderId,
            @AuthenticationPrincipal LoginUser user) {
        return Result.success(emergencyEventService.mine(elderId,user));
    }

    @Operation(summary = "上报紧急求助事件")
    @OperationLog(module = "应急处置", action = "上报紧急求助事件")
    @PreAuthorize("hasAuthority('emergency:report')")
    @PostMapping
    public Result<EmergencyEventVO> reportEmergency(@Valid @RequestBody EmergencyReportRequest request,
                                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("紧急求助已登记",
                emergencyEventService.reportEmergency(request, loginUser));
    }

    @Operation(summary = "管理端分页查询紧急事件（未结案按严重程度优先排序）")
    @PreAuthorize("hasAuthority('emergency:manage')")
    @GetMapping
    public Result<PageResult<EmergencyEventVO>> pageEmergencies(EmergencyQueryRequest query,
                                                                @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(emergencyEventService.pageEmergencies(query, loginUser));
    }

    @Operation(summary = "查询紧急事件详情")
    @PreAuthorize("hasAuthority('emergency:manage')")
    @GetMapping("/{id}")
    public Result<EmergencyEventVO> getDetail(@PathVariable Long id,
                                              @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(emergencyEventService.getDetail(id, loginUser));
    }

    @Operation(summary = "受理紧急事件（REPORTED/DISPATCHED -> PROCESSING）")
    @OperationLog(module = "应急处置", action = "受理紧急事件")
    @PreAuthorize("hasAuthority('emergency:handle')")
    @PutMapping("/{id}/handle")
    public Result<EmergencyEventVO> handleEmergency(@PathVariable Long id,
                                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("已受理紧急事件，请尽快跟进处置",
                emergencyEventService.handleEmergency(id, loginUser));
    }

    @Operation(summary = "结案紧急事件（PROCESSING -> RESOLVED/FALSE_ALARM）")
    @OperationLog(module = "应急处置", action = "结案紧急事件")
    @PreAuthorize("hasAuthority('emergency:handle')")
    @PutMapping("/{id}/resolve")
    public Result<EmergencyEventVO> resolveEmergency(@PathVariable Long id,
                                                     @Valid @RequestBody EmergencyResolveRequest request,
                                                     @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("紧急事件已结案归档",
                emergencyEventService.resolveEmergency(id, request, loginUser));
    }
}
