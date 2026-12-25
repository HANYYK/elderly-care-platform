package com.yilin.elderlycare.module.elder.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.elder.dto.ElderProfileCreateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileQueryRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileUpdateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileVO;
import com.yilin.elderlycare.module.elder.service.ElderProfileService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 老人档案管理接口
 */
@Tag(name = "老人档案管理", description = "社区老人基础信息建档、查询与维护接口")
@RestController
@RequestMapping("/api/v1/elders")
@RequiredArgsConstructor
public class ElderProfileController {

    private final ElderProfileService elderProfileService;

    @Operation(summary = "分页查询老人档案列表")
    @PreAuthorize("hasAuthority('elder:profile:list')")
    @GetMapping
    public Result<PageResult<ElderProfileVO>> pageElders(ElderProfileQueryRequest query,
                                                         @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(elderProfileService.pageElders(query, loginUser));
    }

    @Operation(summary = "流式导出老人档案 CSV")
    @PreAuthorize("hasAuthority('elder:profile:list') and hasAuthority('elder:profile:export')")
    @GetMapping("/export")
    public void exportElders(ElderProfileQueryRequest query,
                             @AuthenticationPrincipal LoginUser loginUser,
                             HttpServletResponse response) throws IOException {
        elderProfileService.exportElders(query, loginUser, response);
    }

    @Operation(summary = "查询老人档案详情")
    @PreAuthorize("hasAuthority('elder:profile:list')")
    @GetMapping("/{id}")
    public Result<ElderProfileVO> getElderDetail(@PathVariable Long id,
                                                 @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(elderProfileService.getElderDetail(id, loginUser));
    }

    @Operation(summary = "新增老人档案")
    @OperationLog(module = "老人档案", action = "新增老人档案")
    @PreAuthorize("hasAuthority('elder:profile:write')")
    @PostMapping
    public Result<Long> createElder(@Valid @RequestBody ElderProfileCreateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("新增老人档案成功", elderProfileService.createElder(request, loginUser));
    }

    @Operation(summary = "修改老人档案")
    @OperationLog(module = "老人档案", action = "修改老人档案")
    @PreAuthorize("hasAuthority('elder:profile:write')")
    @PutMapping("/{id}")
    public Result<Void> updateElder(@PathVariable Long id,
                                    @Valid @RequestBody ElderProfileUpdateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        elderProfileService.updateElder(id, request, loginUser);
        return Result.success("更新老人档案成功", null);
    }

    @Operation(summary = "逻辑删除老人档案")
    @OperationLog(module = "老人档案", action = "删除老人档案")
    @PreAuthorize("hasAuthority('elder:profile:write')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteElder(@PathVariable Long id,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        elderProfileService.deleteElder(id, loginUser);
        return Result.success("删除老人档案成功", null);
    }
}
