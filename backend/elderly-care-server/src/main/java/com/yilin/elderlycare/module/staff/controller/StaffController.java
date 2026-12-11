package com.yilin.elderlycare.module.staff.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.staff.dto.StaffCreateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffQueryRequest;
import com.yilin.elderlycare.module.staff.dto.StaffSkillReplaceRequest;
import com.yilin.elderlycare.module.staff.dto.StaffSkillVO;
import com.yilin.elderlycare.module.staff.dto.StaffStatusRequest;
import com.yilin.elderlycare.module.staff.dto.StaffUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffVO;
import com.yilin.elderlycare.module.staff.service.StaffService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务人员档案与技能关联管理接口
 */
@Tag(name = "服务人员管理", description = "服务人员档案分页、增改、状态变更与技能关联接口")
@RestController
@RequestMapping("/api/v1/staff")
@RequiredArgsConstructor
public class StaffController {

    private final StaffService staffService;

    @Operation(summary = "分页查询服务人员档案")
    @PreAuthorize("hasAnyAuthority('staff:profile:list', 'order:execute')")
    @GetMapping
    public Result<PageResult<StaffVO>> pageStaff(StaffQueryRequest query,
                                               @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(staffService.pageStaff(query, loginUser));
    }

    @Operation(summary = "查询服务人员详情（含技能列表）")
    @PreAuthorize("hasAnyAuthority('staff:profile:list', 'order:execute')")
    @GetMapping("/{id}")
    public Result<StaffVO> getStaffDetail(@PathVariable Long id,
                                          @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(staffService.getStaffDetail(id, loginUser));
    }

    @Operation(summary = "新增服务人员")
    @OperationLog(module = "服务人员", action = "新增服务人员")
    @PreAuthorize("hasAuthority('staff:profile:write')")
    @PostMapping
    public Result<Long> createStaff(@Valid @RequestBody StaffCreateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("新增服务人员成功", staffService.createStaff(request, loginUser));
    }

    @Operation(summary = "修改服务人员档案")
    @OperationLog(module = "服务人员", action = "修改服务人员")
    @PreAuthorize("hasAuthority('staff:profile:write')")
    @PutMapping("/{id}")
    public Result<Void> updateStaff(@PathVariable Long id,
                                    @Valid @RequestBody StaffUpdateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        staffService.updateStaff(id, request, loginUser);
        return Result.success("修改服务人员成功", null);
    }

    @Operation(summary = "修改服务人员在岗状态")
    @OperationLog(module = "服务人员", action = "变更服务人员在岗状态")
    @PreAuthorize("hasAuthority('staff:profile:write')")
    @PatchMapping("/{id}/status")
    public Result<Void> updateStaffStatus(@PathVariable Long id,
                                          @Valid @RequestBody StaffStatusRequest request,
                                          @AuthenticationPrincipal LoginUser loginUser) {
        staffService.updateStaffStatus(id, request.getServiceStatus(), loginUser);
        return Result.success("在岗状态更新成功", null);
    }

    @Operation(summary = "全量替换服务人员技能关联")
    @OperationLog(module = "服务人员", action = "配置服务人员技能")
    @PreAuthorize("hasAuthority('staff:profile:write')")
    @PutMapping("/{id}/skills")
    public Result<List<StaffSkillVO>> replaceStaffSkills(@PathVariable Long id,
                                                         @Valid @RequestBody StaffSkillReplaceRequest request,
                                                         @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("技能配置更新成功", staffService.replaceStaffSkills(id, request, loginUser));
    }
}
