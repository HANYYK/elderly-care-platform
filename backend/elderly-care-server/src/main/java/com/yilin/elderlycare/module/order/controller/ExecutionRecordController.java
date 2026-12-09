package com.yilin.elderlycare.module.order.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.order.dto.CheckInRequest;
import com.yilin.elderlycare.module.order.dto.ExecutionRecordVO;
import com.yilin.elderlycare.module.order.dto.SubmitExecutionRequest;
import com.yilin.elderlycare.module.order.service.ExecutionRecordService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务执行过程记录接口（上门签到、完工提交与过程查询）
 */
@Tag(name = "服务执行记录", description = "服务人员上门签到、完工提交与执行详情查询接口")
@RestController
@RequestMapping("/api/v1/orders/{orderId}/execution")
@RequiredArgsConstructor
public class ExecutionRecordController {

    private final ExecutionRecordService executionRecordService;

    @Operation(summary = "服务人员上门签到")
    @OperationLog(module = "服务执行", action = "上门签到")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/check-in")
    public Result<ExecutionRecordVO> checkIn(@PathVariable Long orderId,
                                             @Valid @RequestBody(required = false) CheckInRequest request,
                                             @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("上门签到成功", executionRecordService.checkIn(orderId, request, loginUser));
    }

    @Operation(summary = "服务人员提交完工总结")
    @OperationLog(module = "服务执行", action = "提交服务完工")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/submit")
    public Result<ExecutionRecordVO> submitExecution(@PathVariable Long orderId,
                                                     @Valid @RequestBody SubmitExecutionRequest request,
                                                     @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("完工记录已提交，待用户确认",
                executionRecordService.submitExecution(orderId, request, loginUser));
    }

    @Operation(summary = "查询订单服务执行记录")
    @PreAuthorize("hasAuthority('order:view')")
    @GetMapping
    public Result<ExecutionRecordVO> getExecutionRecord(@PathVariable Long orderId,
                                                        @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(executionRecordService.getExecutionRecord(orderId, loginUser));
    }
}
