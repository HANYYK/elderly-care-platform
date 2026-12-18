package com.yilin.elderlycare.module.staff.controller;

import com.yilin.elderlycare.common.api.Result;
import com.yilin.elderlycare.common.aspect.OperationLog;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillCreateRequest;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillVO;
import com.yilin.elderlycare.module.staff.service.ServiceSkillService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 服务技能标签字典接口
 */
@Tag(name = "技能字典", description = "服务技能下拉查询与字典维护接口")
@RestController
@RequestMapping("/api/v1/staff/skills")
@RequiredArgsConstructor
public class ServiceSkillController {

    private final ServiceSkillService serviceSkillService;

    @Operation(summary = "查询服务技能列表（默认返回启用中的技能，已登录即可访问）")
    @GetMapping
    public Result<List<ServiceSkillVO>> listSkills(
            @RequestParam(defaultValue = "false") boolean includeDisabled,
            @RequestParam(required = false) String keyword,
            @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success(serviceSkillService.listSkills(includeDisabled, keyword, loginUser));
    }

    @Operation(summary = "新增服务技能标签")
    @OperationLog(module = "技能字典", action = "新增服务技能")
    @PreAuthorize("hasRole('AREA_ADMIN')")
    @PostMapping
    public Result<Long> createSkill(@Valid @RequestBody ServiceSkillCreateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        return Result.success("新增技能成功", serviceSkillService.createSkill(request, loginUser));
    }

    @Operation(summary = "修改服务技能标签")
    @OperationLog(module = "技能字典", action = "修改服务技能")
    @PreAuthorize("hasRole('AREA_ADMIN')")
    @PutMapping("/{id}")
    public Result<Void> updateSkill(@PathVariable Long id,
                                    @Valid @RequestBody ServiceSkillUpdateRequest request,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        serviceSkillService.updateSkill(id, request, loginUser);
        return Result.success("修改技能成功", null);
    }

    @Operation(summary = "删除服务技能标签（已被引用时拒绝）")
    @OperationLog(module = "技能字典", action = "删除服务技能")
    @PreAuthorize("hasRole('AREA_ADMIN')")
    @DeleteMapping("/{id}")
    public Result<Void> deleteSkill(@PathVariable Long id,
                                    @AuthenticationPrincipal LoginUser loginUser) {
        serviceSkillService.deleteSkill(id, loginUser);
        return Result.success("删除技能成功", null);
    }
}
