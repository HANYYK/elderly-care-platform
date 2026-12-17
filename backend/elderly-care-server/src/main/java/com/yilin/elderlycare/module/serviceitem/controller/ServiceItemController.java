package com.yilin.elderlycare.module.serviceitem.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.service.FamilyRelationService;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemCreateRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemQueryRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemStatusRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemStatusResponse;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemUpdateRequest;
import com.yilin.elderlycare.module.serviceitem.dto.ServiceItemVO;
import com.yilin.elderlycare.module.serviceitem.dto.SkillOptionVO;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.module.serviceitem.service.ServiceItemService;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 社区养老服务目录接口（面向移动端与管理端提供真实在架服务项目）
 */
@Tag(name = "服务项目目录", description = "社区养老服务项目与分类统计只读查询接口")
@RestController
@RequestMapping("/api/v1/service-items")
@RequiredArgsConstructor
public class ServiceItemController {

    private static final Map<String, String> CATEGORY_LABEL_MAP = new LinkedHashMap<>();

    static {
        CATEGORY_LABEL_MAP.put("MEAL", "助餐服务");
        CATEGORY_LABEL_MAP.put("CLEANING", "居家保洁");
        CATEGORY_LABEL_MAP.put("BATH", "上门助浴");
        CATEGORY_LABEL_MAP.put("ESCORT", "就医陪诊");
        CATEGORY_LABEL_MAP.put("REHAB", "康复陪伴");
        CATEGORY_LABEL_MAP.put("COMPANION", "关怀陪伴");
    }

    private final ServiceItemMapper serviceItemMapper;
    private final ServiceItemService serviceItemService;
    private final FamilyRelationService familyRelationService;

    @Operation(summary = "查询当前社区可用已上架服务项目列表")
    @PreAuthorize("hasAuthority('service:item:list')")
    @GetMapping
    public Result<List<ServiceItemVO>> listAvailableItems(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long elderId,
            @AuthenticationPrincipal LoginUser loginUser) {
        LambdaQueryWrapper<ServiceItem> wrapper = buildScopedQuery(loginUser, elderId);
        if (StringUtils.hasText(category)) {
            wrapper.eq(ServiceItem::getCategory, category.trim());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(ServiceItem::getItemName, kw)
                    .or().like(ServiceItem::getDescription, kw));
        }
        wrapper.orderByAsc(ServiceItem::getId);
        return Result.success(serviceItemService.toVOList(serviceItemMapper.selectList(wrapper)));
    }

    @Operation(summary = "查询当前社区可用服务分类及项目数量统计")
    @PreAuthorize("hasAuthority('service:item:list')")
    @GetMapping("/categories")
    public Result<List<Map<String, Object>>> listCategories(
            @RequestParam(required = false) Long elderId,
            @AuthenticationPrincipal LoginUser loginUser) {
        List<ServiceItem> items = serviceItemMapper.selectList(buildScopedQuery(loginUser, elderId));
        Map<String, Long> countMap = items.stream()
                .collect(Collectors.groupingBy(ServiceItem::getCategory, Collectors.counting()));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : CATEGORY_LABEL_MAP.entrySet()) {
            long count = countMap.getOrDefault(entry.getKey(), 0L);
            if (count > 0) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("category", entry.getKey());
                row.put("label", entry.getValue());
                row.put("count", count);
                result.add(row);
            }
        }
        return Result.success(result);
    }

    @Operation(summary = "管理端分页查询服务项目（含下架项目）")
    @PreAuthorize("hasAnyRole('AREA_ADMIN','DISPATCHER')")
    @GetMapping("/page")
    public Result<PageResult<ServiceItemVO>> pageItems(ServiceItemQueryRequest query,
                                                       @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(serviceItemService.pageItems(query, loginUser));
    }

    @Operation(summary = "查询启用中的服务技能下拉选项")
    @PreAuthorize("hasAuthority('service:item:list')")
    @GetMapping("/skills")
    public Result<List<SkillOptionVO>> listEnabledSkills() {
        return Result.success(serviceItemService.listEnabledSkills());
    }

    @Operation(summary = "新增服务项目")
    @OperationLog(module = "服务项目", action = "新增服务项目")
    @PreAuthorize("hasAuthority('service:item:write')")
    @PostMapping
    public Result<Long> createItem(@Valid @RequestBody ServiceItemCreateRequest request,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("新增服务项目成功", serviceItemService.createItem(request, loginUser));
    }

    @Operation(summary = "修改服务项目")
    @OperationLog(module = "服务项目", action = "修改服务项目")
    @PreAuthorize("hasAuthority('service:item:write')")
    @PutMapping("/{id}")
    public Result<Void> updateItem(@PathVariable Long id,
                                   @Valid @RequestBody ServiceItemUpdateRequest request,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        serviceItemService.updateItem(id, request, loginUser);
        return Result.success("修改服务项目成功", null);
    }

    @Operation(summary = "上下架服务项目")
    @OperationLog(module = "服务项目", action = "上下架服务项目")
    @PreAuthorize("hasAuthority('service:item:write')")
    @PatchMapping("/{id}/status")
    public Result<ServiceItemStatusResponse> updateStatus(@PathVariable Long id,
                                                          @Valid @RequestBody ServiceItemStatusRequest request,
                                                          @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("状态变更成功", serviceItemService.updateStatus(id, request.getStatus(), loginUser));
    }

    @Operation(summary = "逻辑删除服务项目")
    @OperationLog(module = "服务项目", action = "删除服务项目")
    @PreAuthorize("hasAuthority('service:item:write')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteItem(@PathVariable Long id,
                                   @AuthenticationPrincipal LoginUser loginUser) {
        serviceItemService.deleteItem(id, loginUser);
        return Result.success("删除服务项目成功", null);
    }

    private LambdaQueryWrapper<ServiceItem> buildScopedQuery(LoginUser loginUser, Long elderId) {
        LambdaQueryWrapper<ServiceItem> wrapper = new LambdaQueryWrapper<ServiceItem>()
                .eq(ServiceItem::getStatus, 1);
        if (SecurityScopeUtils.isAreaAdmin(loginUser)) {
            List<Long> visibleIds = SecurityScopeUtils.visibleCommunityIds(loginUser);
            if (visibleIds.isEmpty()) {
                wrapper.apply("1 = 0");
                return wrapper;
            }
            if (elderId != null) {
                ElderProfile elder = familyRelationService.assertCanOperateElder(elderId, loginUser);
                Long commId = elder.getCommunityId();
                wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                        .or().eq(ServiceItem::getCommunityId, commId));
            } else {
                wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                        .or().in(ServiceItem::getCommunityId, visibleIds));
            }
            return wrapper;
        }
        Long targetCommunityId = null;
        if (elderId != null) {
            ElderProfile elder = familyRelationService.assertCanOperateElder(elderId, loginUser);
            targetCommunityId = elder.getCommunityId();
        } else if (loginUser != null && loginUser.getCommunityId() != null) {
            targetCommunityId = loginUser.getCommunityId();
        }

        if (targetCommunityId != null) {
            Long commId = targetCommunityId;
            wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                    .or().eq(ServiceItem::getCommunityId, commId));
        } else {
            wrapper.isNull(ServiceItem::getCommunityId);
        }
        return wrapper;
    }
}
