package com.yilin.elderlycare.module.order.controller;

import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.order.dto.ConfirmRequest;
import com.yilin.elderlycare.module.order.dto.DepartRequest;
import com.yilin.elderlycare.module.order.dto.DepartResultVO;
import com.yilin.elderlycare.module.order.dto.DispatchRejectRequest;
import com.yilin.elderlycare.module.order.dto.DispatchRequest;
import com.yilin.elderlycare.module.order.dto.DispatchResultVO;
import com.yilin.elderlycare.module.order.dto.EvaluationRequest;
import com.yilin.elderlycare.module.order.dto.EvaluationVO;
import com.yilin.elderlycare.module.order.dto.OrderCancelRequest;
import com.yilin.elderlycare.module.order.dto.OrderCreateRequest;
import com.yilin.elderlycare.module.order.dto.OrderDetailVO;
import com.yilin.elderlycare.module.order.dto.OrderQueryRequest;
import com.yilin.elderlycare.module.order.dto.OrderReassignRequest;
import com.yilin.elderlycare.module.order.dto.OrderVO;
import com.yilin.elderlycare.module.order.dto.RecommendStaffVO;
import com.yilin.elderlycare.module.order.dto.ReviewRequest;
import com.yilin.elderlycare.module.order.service.DispatchService;
import com.yilin.elderlycare.module.order.service.EvaluationService;
import com.yilin.elderlycare.module.order.service.ExecutionRecordService;
import com.yilin.elderlycare.module.order.service.OrderReviewService;
import com.yilin.elderlycare.module.order.service.ServiceOrderService;
import com.yilin.elderlycare.module.order.service.StaffRecommendService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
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

import java.io.IOException;
import java.util.List;

/**
 * 养老服务预约下单、审核与推荐派单接口
 */
@Tag(name = "服务订单", description = "服务预约创建、查询、取消、审核与智能推荐派单接口")
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
public class OrderController {

    private final ServiceOrderService serviceOrderService;
    private final OrderReviewService orderReviewService;
    private final StaffRecommendService staffRecommendService;
    private final DispatchService dispatchService;
    private final ExecutionRecordService executionRecordService;
    private final EvaluationService evaluationService;

    @PostMapping("/{id}/reveal")
    @PreAuthorize("hasAuthority('privacy:sensitive:view') and hasAuthority('order:view')")
    public Result<OrderDetailVO> reveal(@PathVariable Long id,@AuthenticationPrincipal LoginUser user,
                                        HttpServletResponse response) {
        response.setHeader("Cache-Control","private, no-store");
        return Result.success(serviceOrderService.detail(id,user,true));
    }

    @GetMapping("/family-summary")
    @PreAuthorize("hasRole('FAMILY') and hasAuthority('order:view')")
    public Result<java.util.List<java.util.Map<String,Object>>> familySummary(@AuthenticationPrincipal LoginUser user) {
        return Result.success(serviceOrderService.familySummary(user));
    }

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

    @Operation(summary = "流式导出服务订单 CSV")
    @PreAuthorize("hasAuthority('order:view') and hasAuthority('order:export')")
    @GetMapping("/export")
    public void exportOrders(OrderQueryRequest query,
                             @AuthenticationPrincipal LoginUser loginUser,
                             HttpServletResponse response) throws IOException {
        serviceOrderService.exportOrders(query, loginUser, response);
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

    @Operation(summary = "审核服务订单（通过或驳回）")
    @OperationLog(module = "服务订单", action = "审核服务订单")
    @PreAuthorize("hasAuthority('order:review')")
    @PutMapping("/{id}/review")
    public Result<Void> reviewOrder(@PathVariable Long id,
                                    @Valid @RequestBody ReviewRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        orderReviewService.reviewOrder(id, request, loginUser);
        return Result.success("审核操作完成", null);
    }

    @Operation(summary = "智能推荐派单候选人员（100分制Top3）")
    @PreAuthorize("hasAuthority('order:dispatch')")
    @GetMapping("/{id}/recommend-staff")
    public Result<List<RecommendStaffVO>> recommendStaff(@PathVariable Long id,
                                                       @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(staffRecommendService.recommendTopStaff(id, loginUser));
    }

    @Operation(summary = "确认派单（占用排班名额）")
    @OperationLog(module = "服务订单", action = "确认派单")
    @PreAuthorize("hasAuthority('order:dispatch')")
    @PostMapping("/{id}/dispatch")
    public Result<DispatchResultVO> dispatchOrder(@PathVariable Long id,
                                                  @Valid @RequestBody DispatchRequest request,
                                                  @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("派单成功", dispatchService.dispatchOrder(id, request, loginUser));
    }

    @Operation(summary = "人工改派（将待接单订单退回待派单队列并释放原排班名额）")
    @OperationLog(module = "服务订单", action = "人工改派退回待派单")
    @PreAuthorize("hasAuthority('order:dispatch')")
    @PostMapping("/{id}/dispatch/reassign")
    public Result<Void> reassignDispatch(@PathVariable Long id,
                                         @RequestBody(required = false) @Valid OrderReassignRequest request,
                                         @AuthenticationPrincipal LoginUser loginUser) {
        dispatchService.reassignDispatch(id, request, loginUser);
        return Result.success("已退回待派单队列，请重新选择服务人员", null);
    }

    @Operation(summary = "服务人员接单")
    @OperationLog(module = "服务订单", action = "派单接单")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/{id}/dispatch/accept")
    public Result<Void> acceptDispatch(@PathVariable Long id,
                                       @AuthenticationPrincipal LoginUser loginUser) {
        dispatchService.acceptDispatch(id, loginUser);
        return Result.success("已确认接单", null);
    }

    @Operation(summary = "服务人员拒单并释放排班名额")
    @OperationLog(module = "服务订单", action = "派单拒单")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/{id}/dispatch/reject")
    public Result<Void> rejectDispatch(@PathVariable Long id,
                                       @Valid @RequestBody DispatchRejectRequest request,
                                       @AuthenticationPrincipal LoginUser loginUser) {
        dispatchService.rejectDispatch(id, request, loginUser);
        return Result.success("已拒单并退回待派单队列", null);
    }

    @Operation(summary = "服务人员出发留痕（仅记录出发工作节点，经纬度可选）")
    @OperationLog(module = "服务订单", action = "服务人员出发")
    @PreAuthorize("hasAuthority('order:execute')")
    @PostMapping("/{id}/depart")
    public Result<DepartResultVO> departOrder(@PathVariable Long id,
                                              @RequestBody(required = false) @Valid DepartRequest request,
                                              @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("已记录出发信息", executionRecordService.departOrder(id, request, loginUser));
    }

    @Operation(summary = "确认服务完成（老人/已绑定家属或本社区调度员代确认）")
    @OperationLog(module = "服务订单", action = "确认服务完成")
    @PreAuthorize("hasAuthority('order:confirm')")
    @PostMapping("/{id}/confirm")
    public Result<Void> confirmOrder(@PathVariable Long id,
                                     @RequestBody(required = false) @Valid ConfirmRequest request,
                                     @AuthenticationPrincipal LoginUser loginUser) {
        evaluationService.confirmOrder(id, request, loginUser);
        return Result.success("服务已确认完成", null);
    }

    @Operation(summary = "提交多维服务评价并回写人员综合评分")
    @OperationLog(module = "服务订单", action = "提交服务评价")
    @PreAuthorize("hasAuthority('order:evaluate')")
    @PostMapping("/{id}/evaluation")
    public Result<EvaluationVO> submitEvaluation(@PathVariable Long id,
                                                 @Valid @RequestBody EvaluationRequest request,
                                                 @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("评价提交成功", evaluationService.submitEvaluation(id, request, loginUser));
    }

    @Operation(summary = "查询订单服务评价")
    @PreAuthorize("hasAuthority('order:view')")
    @GetMapping("/{id}/evaluation")
    public Result<EvaluationVO> getEvaluation(@PathVariable Long id,
                                              @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(evaluationService.getEvaluation(id, loginUser));
    }
}
