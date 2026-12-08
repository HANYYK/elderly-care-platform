package com.yilin.elderlycare.module.order.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.order.dto.OrderCancelRequest;
import com.yilin.elderlycare.module.order.dto.OrderCreateRequest;
import com.yilin.elderlycare.module.order.dto.OrderDetailVO;
import com.yilin.elderlycare.module.order.dto.OrderQueryRequest;
import com.yilin.elderlycare.module.order.dto.OrderVO;
import com.yilin.elderlycare.module.order.service.ServiceOrderService;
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
 * 养老服务预约下单与订单查询接口
 */
@Tag(name = "服务订单", description = "服务预约创建、多角色隔离分页查询、详情与取消接口")
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final ServiceOrderService serviceOrderService;

    @Operation(summary = "提交服务预约下单")
    @OperationLog(module = "服务订单", action = "创建服务预约")
    @PreAuthorize("hasAuthority('order:create')")
    @PostMapping
    public Result<Long> createOrder(@Valid @RequestBody OrderCreateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("预约提交成功", serviceOrderService.createOrder(request, loginUser));
    }

    @Operation(summary = "分页查询服务订单")
    @PreAuthorize("hasAuthority('order:view')")
    @GetMapping
    public Result<PageResult<OrderVO>> pageOrders(OrderQueryRequest query,
                                                  @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(serviceOrderService.pageOrders(query, loginUser));
    }

    @Operation(summary = "查询服务订单详情")
    @PreAuthorize("hasAuthority('order:view')")
    @GetMapping("/{id}")
    public Result<OrderDetailVO> getOrderDetail(@PathVariable Long id,
                                                @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(serviceOrderService.getOrderDetail(id, loginUser));
    }

    @Operation(summary = "取消服务订单")
    @OperationLog(module = "服务订单", action = "取消服务订单")
    @PreAuthorize("hasAuthority('order:cancel')")
    @PostMapping("/{id}/cancel")
    public Result<Void> cancelOrder(@PathVariable Long id,
                                    @Valid @RequestBody OrderCancelRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        serviceOrderService.cancelOrder(id, request, loginUser);
        return Result.success("订单已取消", null);
    }
}
