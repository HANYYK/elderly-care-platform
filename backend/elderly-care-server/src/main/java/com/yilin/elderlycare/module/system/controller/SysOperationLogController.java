package com.yilin.elderlycare.module.system.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.module.system.dto.OperationLogQueryRequest;
import com.yilin.elderlycare.module.system.dto.OperationLogVO;
import com.yilin.elderlycare.module.system.service.OperationLogService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统操作审计日志只读查询接口
 */
@Tag(name = "操作审计日志", description = "系统操作审计日志分页查询接口（只读）")
@RestController
@RequestMapping("/api/v1/system/logs")
@RequiredArgsConstructor
public class SysOperationLogController {

    private final OperationLogService operationLogService;

    @Operation(summary = "分页查询操作审计日志")
    @PreAuthorize("hasAuthority('system:log:list')")
    @GetMapping
    public Result<PageResult<OperationLogVO>> pageLogs(OperationLogQueryRequest query,
                                                       @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(operationLogService.pageLogs(query, loginUser));
    }
}
