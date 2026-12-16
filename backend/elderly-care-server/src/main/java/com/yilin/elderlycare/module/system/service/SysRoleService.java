package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.system.dto.PermissionVO;
import com.yilin.elderlycare.module.system.dto.RoleCreateRequest;
import com.yilin.elderlycare.module.system.dto.RoleUpdateRequest;
import com.yilin.elderlycare.module.system.dto.RoleVO;
import com.yilin.elderlycare.module.system.entity.SysPermission;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysRolePermission;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.SysPermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysRolePermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色与权限管理服务
 */
@Service
@RequiredArgsConstructor
public class SysRoleService {

    private static final Set<String> ADMIN_REQUIRED_PERMS = Set.of(
            "dashboard:view",
            "system:user:list",
            "system:user:create",
            "system:user:update",
            "system:user:delete",
            "system:role:list",
            "system:role:create",
            "system:role:update",
            "system:role:assign",
            "system:role:delete"
    );

    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;
    private final SysUserRoleMapper sysUserRoleMapper;

    public List<RoleVO> listRoles() {
        List<SysRole> roles = sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        if (roles.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, List<Long>> rolePermMap = sysRolePermissionMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(
                        SysRolePermission::getRoleId,
                        Collectors.mapping(SysRolePermission::getPermissionId, Collectors.toList())));
        Map<Long, Long> roleUserCountMap = new HashMap<>();
        for (Map<String, Object> row : sysUserRoleMapper.countUsersByRole()) {
            Object roleIdObj = row.get("roleId");
            Object countObj = row.get("userCount");
            if (roleIdObj instanceof Number rId && countObj instanceof Number cnt) {
                roleUserCountMap.put(rId.longValue(), cnt.longValue());
            }
        }

        return roles.stream().map(role -> {
            RoleVO vo = new RoleVO();
            vo.setId(role.getId());
            vo.setRoleCode(role.getRoleCode());
            vo.setRoleName(role.getRoleName());
            vo.setDataScope(role.getDataScope());
            vo.setDescription(role.getDescription());
            vo.setIsBuiltin(role.getIsBuiltin());
            vo.setStatus(role.getStatus());
            vo.setUserCount(roleUserCountMap.getOrDefault(role.getId(), 0L));
            vo.setPermissionIds(rolePermMap.getOrDefault(role.getId(), Collections.emptyList()));
            vo.setCreateTime(role.getCreateTime());
            return vo;
        }).toList();
    }

    public Long createRole(RoleCreateRequest request) {
        String code = request.getRoleCode().trim();
        Long exists = sysRoleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, code));
        if (exists > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "角色编码已存在");
        }
        SysRole role = new SysRole();
        role.setRoleCode(code);
        role.setRoleName(request.getRoleName().trim());
        role.setDataScope(request.getDataScope().trim());
        role.setDescription(request.getDescription());
        role.setIsBuiltin(0);
        role.setStatus(1);
        sysRoleMapper.insert(role);
        return role.getId();
    }

    public void updateRole(Long id, RoleUpdateRequest request) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "角色不存在");
        }
        String newDataScope = request.getDataScope().trim();
        if (Integer.valueOf(1).equals(role.getIsBuiltin()) && !Objects.equals(role.getDataScope(), newDataScope)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "内置核心角色不允许修改数据范围");
        }
        role.setRoleName(request.getRoleName().trim());
        role.setDataScope(newDataScope);
        role.setDescription(request.getDescription());
        if (request.getStatus() != null) {
            if (Integer.valueOf(1).equals(role.getIsBuiltin()) && Integer.valueOf(0).equals(request.getStatus())) {
                throw new BusinessException("内置核心角色不允许停用");
            }
            role.setStatus(request.getStatus());
        }
        sysRoleMapper.updateById(role);
    }

    @Transactional(rollbackFor = Exception.class)
    public void assignPermissions(Long roleId, List<Long> permissionIds) {
        assignPermissions(roleId, permissionIds, extractCurrentLoginUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public void assignPermissions(Long roleId, List<Long> permissionIds, LoginUser operator) {
        SysRole role = sysRoleMapper.selectById(roleId);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "角色不存在");
        }
        if (operator != null && !SecurityScopeUtils.isAdmin(operator)
                && Integer.valueOf(1).equals(role.getIsBuiltin())
                && RoleCode.ADMIN.equalsIgnoreCase(role.getRoleCode())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "非系统管理员不允许修改 ADMIN 角色权限");
        }
        List<Long> distinctIds = permissionIds.stream().distinct().toList();
        if (!distinctIds.isEmpty()) {
            List<SysPermission> selectedPerms = sysPermissionMapper.selectList(
                    new LambdaQueryWrapper<SysPermission>().in(SysPermission::getId, distinctIds));
            if (selectedPerms.size() != distinctIds.size()) {
                throw new BusinessException("包含无效的权限ID");
            }
            if (operator != null && !SecurityScopeUtils.isAdmin(operator)) {
                Set<String> operatorPerms = operator.getPermissions() == null
                        ? Collections.emptySet()
                        : Set.copyOf(operator.getPermissions());
                for (SysPermission perm : selectedPerms) {
                    if (!operatorPerms.contains(perm.getPermCode())) {
                        throw new BusinessException(ResultCode.FORBIDDEN, "不能分配超出自身权限范围的权限");
                    }
                }
            }
            if (Integer.valueOf(1).equals(role.getIsBuiltin())
                    && RoleCode.ADMIN.equalsIgnoreCase(role.getRoleCode())) {
                Set<String> selectedCodes = selectedPerms.stream()
                        .map(SysPermission::getPermCode)
                        .collect(Collectors.toSet());
                if (!selectedCodes.containsAll(ADMIN_REQUIRED_PERMS)) {
                    throw new BusinessException("内置系统管理员必须保留基础系统管理权限，防止权限锁死");
                }
            }
        } else if (Integer.valueOf(1).equals(role.getIsBuiltin())
                && RoleCode.ADMIN.equalsIgnoreCase(role.getRoleCode())) {
            throw new BusinessException("内置系统管理员必须保留基础系统管理权限，防止权限锁死");
        }

        sysRolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>()
                .eq(SysRolePermission::getRoleId, roleId));
        LocalDateTime now = LocalDateTime.now();
        for (Long permId : distinctIds) {
            SysRolePermission rel = new SysRolePermission();
            rel.setRoleId(roleId);
            rel.setPermissionId(permId);
            rel.setCreateTime(now);
            sysRolePermissionMapper.insert(rel);
        }
    }

    private LoginUser extractCurrentLoginUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser lu) {
            return lu;
        }
        return null;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Long id) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "角色不存在");
        }
        if (Integer.valueOf(1).equals(role.getIsBuiltin())) {
            throw new BusinessException("内置角色不允许删除");
        }
        Long userCount = sysUserRoleMapper.selectCount(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, id));
        if (userCount > 0) {
            throw new BusinessException("该角色仍关联有用户，请先解除用户关联");
        }
        sysRolePermissionMapper.delete(new LambdaQueryWrapper<SysRolePermission>()
                .eq(SysRolePermission::getRoleId, id));
        sysRoleMapper.deleteById(id);
    }

    public List<PermissionVO> listPermissions() {
        return sysPermissionMapper.selectList(new LambdaQueryWrapper<SysPermission>()
                        .orderByAsc(SysPermission::getSortOrder)
                        .orderByAsc(SysPermission::getId))
                .stream()
                .map(p -> {
                    PermissionVO vo = new PermissionVO();
                    vo.setId(p.getId());
                    vo.setParentId(p.getParentId());
                    vo.setPermCode(p.getPermCode());
                    vo.setPermName(p.getPermName());
                    vo.setPermType(p.getPermType());
                    vo.setRoutePath(p.getRoutePath());
                    vo.setSortOrder(p.getSortOrder());
                    vo.setStatus(p.getStatus());
                    return vo;
                })
                .toList();
    }
}
