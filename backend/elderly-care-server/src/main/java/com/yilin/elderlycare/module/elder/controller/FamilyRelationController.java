package com.yilin.elderlycare.module.elder.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.elder.dto.FamilyBindQueryRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyBindRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyBindReviewRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyRelationVO;
import com.yilin.elderlycare.module.elder.service.FamilyRelationService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

import java.util.List;

/**
 * 老人与家属关系绑定及审核接口
 */
@Tag(name = "家属绑定管理", description = "家属提交绑定申请、我的绑定查询、社区审核与解除绑定接口")
@RestController
@RequestMapping("/api/v1/family-bindings")
@RequiredArgsConstructor
public class FamilyRelationController {

    private final FamilyRelationService familyRelationService;

    @Operation(summary = "家属提交老人绑定申请")
    @OperationLog(module = "家属绑定", action = "提交家属绑定申请")
    @PreAuthorize("hasAuthority('elder:family:apply')")
    @PostMapping
    public Result<Long> applyBinding(@Valid @RequestBody FamilyBindRequest request,
                                     @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("绑定申请已提交，等待社区审核", familyRelationService.applyBinding(request, loginUser));
    }

    @Operation(summary = "管理端分页查询家属绑定申请")
    @PreAuthorize("hasAuthority('elder:family:review')")
    @GetMapping
    public Result<PageResult<FamilyRelationVO>> pageBindings(FamilyBindQueryRequest query,
                                                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(familyRelationService.pageBindings(query, loginUser));
    }

    @Operation(summary = "查询当前家属账号的绑定列表")
    @PreAuthorize("hasAuthority('elder:family:apply')")
    @GetMapping("/mine")
    public Result<List<FamilyRelationVO>> listMyBindings(@AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(familyRelationService.listMyBindings(loginUser));
    }

    @Operation(summary = "审核家属绑定申请（通过或驳回）")
    @OperationLog(module = "家属绑定", action = "审核家属绑定申请")
    @PreAuthorize("hasAuthority('elder:family:review')")
    @PutMapping("/{id}/review")
    public Result<Void> reviewBinding(@PathVariable Long id,
                                      @Valid @RequestBody FamilyBindReviewRequest request,
                                      @AuthenticationPrincipal LoginUser loginUser) {
        familyRelationService.reviewBinding(id, request, loginUser);
        return Result.success(Boolean.TRUE.equals(request.getPass()) ? "已审核通过" : "已驳回申请", null);
    }

    @Operation(summary = "解除已审核通过的家属绑定关系")
    @OperationLog(module = "家属绑定", action = "解除家属绑定")
    @PreAuthorize("hasAnyAuthority('elder:family:review', 'elder:family:apply')")
    @DeleteMapping("/{id}")
    public Result<Void> unbind(@PathVariable Long id,
                               @AuthenticationPrincipal LoginUser loginUser) {
        familyRelationService.unbind(id, loginUser);
        return Result.success("已解除绑定关系", null);
    }
}
