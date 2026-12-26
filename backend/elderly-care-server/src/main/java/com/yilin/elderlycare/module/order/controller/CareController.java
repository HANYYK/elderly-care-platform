package com.yilin.elderlycare.module.order.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.order.dto.CareEvent;
import com.yilin.elderlycare.module.order.dto.OrderCreateRequest;
import com.yilin.elderlycare.module.order.service.CareService;
import com.yilin.elderlycare.security.LoginUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/orders")
public class CareController {
    private final CareService care;

    public record Plan(@NotNull @Valid OrderCreateRequest booking,
                       @NotNull @Size(min=2, max=24) List<@NotNull LocalDate> dates) {}
    public record Follow(String action, String result) {}

    @GetMapping("/timeline/{elderId}")
    @PreAuthorize("hasAnyRole('ELDER','FAMILY') and hasAuthority('order:view')")
    public Result<List<CareEvent>> events(@PathVariable Long elderId, @RequestParam(defaultValue="1") int page,
                                         @AuthenticationPrincipal LoginUser user) {
        return Result.success(care.timeline(elderId, page, user));
    }

    @PostMapping("/{id}/follow")
    @PreAuthorize("hasRole('DISPATCHER') and hasAuthority('order:review')")
    @OperationLog(module="照护跟进", action="处理服务异常")
    public Result<Void> follow(@PathVariable Long id, @RequestBody Follow body, @AuthenticationPrincipal LoginUser user) {
        care.follow(id, body.action(), body.result(), user);
        return Result.success();
    }

    @PostMapping("/plans")
    @PreAuthorize("hasAnyRole('ELDER','FAMILY') and hasAuthority('order:create')")
    @OperationLog(module="周期预约", action="创建预约计划")
    public Result<Long> book(@Valid @RequestBody Plan plan, @AuthenticationPrincipal LoginUser user) {
        return Result.success(care.bookPlan(plan.booking(), plan.dates(), user));
    }

    @PostMapping("/{id}/plan/{action}")
    @PreAuthorize("hasAnyRole('ELDER','FAMILY') and hasAuthority('order:cancel')")
    @OperationLog(module="周期预约", action="更新预约计划")
    public Result<Integer> change(@PathVariable Long id, @PathVariable String action,
                                  @AuthenticationPrincipal LoginUser user) {
        return Result.success(care.changePlan(id, action, user));
    }
}
