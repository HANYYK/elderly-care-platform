package com.yilin.elderlycare.module.elder.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.elder.dto.AssessmentSubmitRequest;
import com.yilin.elderlycare.module.elder.dto.AssessmentVO;
import com.yilin.elderlycare.module.elder.service.NeedAssessmentService;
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

import java.util.List;

/**
 * 社区养老需求辅助评估接口（非医学诊断，仅作社区养老服务分级与项目参考）
 */
@Tag(name = "养老需求辅助评估", description = "社区养老需求辅助评估提交与历史记录查询（非医学诊断）")
@RestController
@RequestMapping("/api/v1/elders/{elderId}/assessments")
@RequiredArgsConstructor
public class NeedAssessmentController {

    private final NeedAssessmentService needAssessmentService;

    @Operation(summary = "提交老人养老需求辅助评估（非医学诊断）")
    @OperationLog(module = "需求评估", action = "提交养老需求辅助评估")
    @PreAuthorize("hasAuthority('elder:assessment:create')")
    @PostMapping
    public Result<AssessmentVO> submitAssessment(@PathVariable Long elderId,
                                                 @Valid @RequestBody AssessmentSubmitRequest request,
                                                 @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("需求辅助评估已保存（仅作社区服务安排参考，非医学诊断）",
                needAssessmentService.submitAssessment(elderId, request, loginUser));
    }

    @Operation(summary = "查询老人历史需求辅助评估列表（按评估时间倒序）")
    @PreAuthorize("hasAuthority('elder:assessment:view')")
    @GetMapping
    public Result<List<AssessmentVO>> listByElder(@PathVariable Long elderId,
                                                  @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(needAssessmentService.listByElder(elderId, loginUser));
    }

    @Operation(summary = "查询老人最近一次需求辅助评估")
    @PreAuthorize("hasAuthority('elder:assessment:view')")
    @GetMapping("/latest")
    public Result<AssessmentVO> getLatestByElder(@PathVariable Long elderId,
                                                 @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(needAssessmentService.getLatestByElder(elderId, loginUser));
    }
}
