package com.yilin.elderlycare.module.staff.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleBatchRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleBatchResponse;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleCreateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleQueryRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.StaffScheduleVO;
import com.yilin.elderlycare.module.staff.service.StaffScheduleService;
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

/**
 * 服务人员排班管理接口
 */
@Tag(name = "排班管理", description = "服务人员排班查询、单条维护与批量生成接口")
@RestController
@RequestMapping("/api/v1/staff/schedules")
@RequiredArgsConstructor
public class StaffScheduleController {

    private final StaffScheduleService staffScheduleService;

    @Operation(summary = "分页或按日期区间查询排班列表")
    @PreAuthorize("hasAuthority('staff:schedule:list')")
    @GetMapping
    public Result<PageResult<StaffScheduleVO>> pageSchedules(StaffScheduleQueryRequest query,
                                                           @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(staffScheduleService.pageSchedules(query, loginUser));
    }

    @Operation(summary = "单条新增服务人员排班")
    @OperationLog(module = "排班管理", action = "单条新增排班")
    @PreAuthorize("hasAuthority('staff:schedule:write')")
    @PostMapping
    public Result<Long> createSchedule(@Valid @RequestBody StaffScheduleCreateRequest request,
                                       @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("新增排班成功", staffScheduleService.createSchedule(request, loginUser));
    }

    @Operation(summary = "修改排班容量与状态（禁止修改已占单数）")
    @OperationLog(module = "排班管理", action = "修改排班")
    @PreAuthorize("hasAuthority('staff:schedule:write')")
    @PutMapping("/{id}")
    public Result<Void> updateSchedule(@PathVariable Long id,
                                       @Valid @RequestBody StaffScheduleUpdateRequest request,
                                       @AuthenticationPrincipal LoginUser loginUser) {
        staffScheduleService.updateSchedule(id, request, loginUser);
        return Result.success("修改排班成功", null);
    }

    @Operation(summary = "删除空闲排班记录（已占单拒绝删除）")
    @OperationLog(module = "排班管理", action = "删除排班")
    @PreAuthorize("hasAuthority('staff:schedule:write')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteSchedule(@PathVariable Long id,
                                       @AuthenticationPrincipal LoginUser loginUser) {
        staffScheduleService.deleteSchedule(id, loginUser);
        return Result.success("删除排班成功", null);
    }

    @Operation(summary = "批量生成服务人员排班（已存在自动跳过并统计）")
    @OperationLog(module = "排班管理", action = "批量生成排班")
    @PreAuthorize("hasAuthority('staff:schedule:write')")
    @PostMapping("/batch")
    public Result<StaffScheduleBatchResponse> batchCreateSchedules(
            @Valid @RequestBody StaffScheduleBatchRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("批量排班执行完成", staffScheduleService.batchCreateSchedules(request, loginUser));
    }
}
