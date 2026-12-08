package com.yilin.elderlycare.module.serviceitem.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.module.serviceitem.entity.ServiceItem;
import com.yilin.elderlycare.module.serviceitem.mapper.ServiceItemMapper;
import com.yilin.elderlycare.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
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

    @Operation(summary = "查询当前社区可用已上架服务项目列表")
    @PreAuthorize("hasAuthority('service:item:list')")
    @GetMapping
    public Result<List<ServiceItem>> listAvailableItems(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @AuthenticationPrincipal LoginUser loginUser) {
        LambdaQueryWrapper<ServiceItem> wrapper = buildScopedQuery(loginUser);
        if (StringUtils.hasText(category)) {
            wrapper.eq(ServiceItem::getCategory, category.trim());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(ServiceItem::getItemName, kw)
                    .or().like(ServiceItem::getDescription, kw));
        }
        wrapper.orderByAsc(ServiceItem::getId);
        return Result.success(serviceItemMapper.selectList(wrapper));
    }

    @Operation(summary = "查询当前社区可用服务分类及项目数量统计")
    @PreAuthorize("hasAuthority('service:item:list')")
    @GetMapping("/categories")
    public Result<List<Map<String, Object>>> listCategories(@AuthenticationPrincipal LoginUser loginUser) {
        List<ServiceItem> items = serviceItemMapper.selectList(buildScopedQuery(loginUser));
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

    private LambdaQueryWrapper<ServiceItem> buildScopedQuery(LoginUser loginUser) {
        LambdaQueryWrapper<ServiceItem> wrapper = new LambdaQueryWrapper<ServiceItem>()
                .eq(ServiceItem::getStatus, 1);
        if (loginUser != null && loginUser.getCommunityId() != null) {
            Long commId = loginUser.getCommunityId();
            wrapper.and(w -> w.isNull(ServiceItem::getCommunityId)
                    .or().eq(ServiceItem::getCommunityId, commId));
        }
        return wrapper;
    }
}
