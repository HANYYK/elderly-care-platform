package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.system.dto.UserCreateRequest;
import com.yilin.elderlycare.module.system.dto.UserUpdateRequest;
import com.yilin.elderlycare.module.system.dto.UserVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysPermission;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysRolePermission;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysPermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysRolePermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 用户管理业务服务
 */
@Service
@RequiredArgsConstructor
public class SysUserService {

    private static final Pattern PASSWORD_STRENGTH_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)\\S{8,32}$");
    private static final Set<String> VALID_USER_TYPES = Set.of(
            RoleCode.ADMIN,
            RoleCode.DISPATCHER,
            RoleCode.WORKER,
            RoleCode.ELDER,
            RoleCode.FAMILY
    );

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final PasswordEncoder passwordEncoder;

    public PageResult<UserVO> pageUsers(long pageNum, long pageSize, String keyword, Integer status, String roleCode) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(SysUser::getUsername, kw)
                    .or().like(SysUser::getRealName, kw)
                    .or().like(SysUser::getPhone, kw));
        }
        if (status != null) {
            wrapper.eq(SysUser::getStatus, status);
        }
        if (StringUtils.hasText(roleCode)) {
            SysRole role = sysRoleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                    .eq(SysRole::getRoleCode, roleCode.trim())
                    .last("LIMIT 1"));
            if (role == null) {
                return new PageResult<>(0, pageNum, pageSize, Collections.emptyList());
            }
            List<Long> matchedUserIds = sysUserRoleMapper.selectList(
                            new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, role.getId()))
                    .stream()
                    .map(SysUserRole::getUserId)
                    .toList();
            if (matchedUserIds.isEmpty()) {
                return new PageResult<>(0, pageNum, pageSize, Collections.emptyList());
            }
            wrapper.in(SysUser::getId, matchedUserIds);
        }
        wrapper.orderByDesc(SysUser::getId);

        Page<SysUser> page = sysUserMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
        List<SysUser> users = page.getRecords();
        if (users.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
        Map<Long, SysRole> roleMap = sysRoleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getId, Function.identity(), (a, b) -> a));

        List<Long> userIds = users.stream().map(SysUser::getId).toList();
        Map<Long, List<SysUserRole>> userRoleMap = sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getUserId, userIds))
                .stream()
                .collect(Collectors.groupingBy(SysUserRole::getUserId));

        List<UserVO> records = users.stream()
                .map(user -> toUserVO(user, communityMap, roleMap, userRoleMap.getOrDefault(user.getId(), Collections.emptyList())))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), records);
    }

    public UserVO getUserDetail(Long id) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
        Map<Long, SysRole> roleMap = sysRoleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getId, Function.identity(), (a, b) -> a));
        List<SysUserRole> userRoles = sysUserRoleMapper.selectList(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        return toUserVO(user, communityMap, roleMap, userRoles);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createUser(UserCreateRequest request) {
        return createUser(request, extractCurrentLoginUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createUser(UserCreateRequest request, LoginUser operator) {
        String username = request.getUsername().trim();
        Long exists = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (exists > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "登录账号已存在");
        }
        if (!PASSWORD_STRENGTH_PATTERN.matcher(request.getPassword()).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "初始密码需为8-32位且同时包含字母和数字");
        }

        validateCommunityExists(request.getCommunityId());
        Map<Long, SysRole> targetRoleMap = validateRolesExist(request.getRoleIds());
        assertCanAssignRoles(operator, targetRoleMap);
        String userType = validateUserType(request.getUserType());

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setRealName(request.getRealName().trim());
        user.setPhone(StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null);
        user.setGender(request.getGender() != null ? request.getGender() : 0);
        user.setCommunityId(request.getCommunityId());
        user.setUserType(userType);
        user.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        user.setTokenVersion(0);
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "登录账号已存在或已被历史账号占用");
        }

        bindUserRoles(user.getId(), request.getRoleIds());
        return user.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUser(Long id, UserUpdateRequest request, Long operatorUserId) {
        updateUser(id, request, operatorUserId, extractCurrentLoginUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUser(Long id, UserUpdateRequest request, Long operatorUserId, LoginUser operator) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if ("admin".equalsIgnoreCase(user.getUsername()) && Integer.valueOf(0).equals(request.getStatus())) {
            throw new BusinessException("内置系统管理员账号不允许禁用");
        }
        if (Objects.equals(id, operatorUserId) && Integer.valueOf(0).equals(request.getStatus())) {
            throw new BusinessException("不能禁用当前正在使用的账号");
        }

        validateCommunityExists(request.getCommunityId());
        Map<Long, SysRole> targetRoleMap = validateRolesExist(request.getRoleIds());
        assertCanAssignRoles(operator, targetRoleMap);
        if ("admin".equalsIgnoreCase(user.getUsername())) {
            boolean hasAdminRole = targetRoleMap.values().stream()
                    .anyMatch(r -> RoleCode.ADMIN.equalsIgnoreCase(r.getRoleCode()));
            if (!hasAdminRole) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "内置系统管理员账号必须保留 ADMIN 角色");
            }
        }
        String userType = validateUserType(request.getUserType());

        user.setRealName(request.getRealName().trim());
        user.setPhone(StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null);
        user.setGender(request.getGender() != null ? request.getGender() : 0);
        user.setCommunityId(request.getCommunityId());
        user.setUserType(userType);
        boolean revokeExistingSessions = false;
        if (request.getStatus() != null) {
            if (Integer.valueOf(0).equals(request.getStatus())) {
                revokeExistingSessions = true;
            }
            user.setStatus(request.getStatus());
        }
        if (StringUtils.hasText(request.getPassword())) {
            if (!PASSWORD_STRENGTH_PATTERN.matcher(request.getPassword()).matches()) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "重置密码需为8-32位且同时包含字母和数字");
            }
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            revokeExistingSessions = true;
        }
        if (revokeExistingSessions) {
            user.setTokenVersion((user.getTokenVersion() != null ? user.getTokenVersion() : 0) + 1);
        }
        sysUserMapper.updateById(user);

        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        bindUserRoles(id, request.getRoleIds());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status, Long operatorUserId) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if ("admin".equalsIgnoreCase(user.getUsername()) && Integer.valueOf(0).equals(status)) {
            throw new BusinessException("内置系统管理员账号不允许禁用");
        }
        if (Objects.equals(id, operatorUserId) && Integer.valueOf(0).equals(status)) {
            throw new BusinessException("不能禁用当前登录账号");
        }
        SysUser update = new SysUser();
        update.setId(id);
        update.setStatus(status);
        if (Integer.valueOf(0).equals(status)) {
            update.setTokenVersion((user.getTokenVersion() != null ? user.getTokenVersion() : 0) + 1);
        }
        sysUserMapper.updateById(update);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id, Long operatorUserId) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if ("admin".equalsIgnoreCase(user.getUsername())) {
            throw new BusinessException("内置系统管理员账号不允许删除");
        }
        if (Objects.equals(id, operatorUserId)) {
            throw new BusinessException("不能删除当前登录账号");
        }
        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        sysUserMapper.deleteById(id);
    }

    private void validateCommunityExists(Long communityId) {
        if (communityId != null && communityInfoMapper.selectById(communityId) == null) {
            throw new BusinessException("所选社区不存在");
        }
    }

    private String validateUserType(String rawUserType) {
        String normalized = rawUserType != null ? rawUserType.trim() : "";
        if (!VALID_USER_TYPES.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "不支持的账号业务分类，请选择 ADMIN/DISPATCHER/WORKER/ELDER/FAMILY");
        }
        return normalized;
    }

    private Map<Long, SysRole> validateRolesExist(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            throw new BusinessException("请至少选择一个角色");
        }
        List<Long> distinctIds = roleIds.stream().distinct().toList();
        List<SysRole> roles = sysRoleMapper.selectList(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, distinctIds));
        if (roles.size() != distinctIds.size()) {
            throw new BusinessException("包含不存在的角色ID");
        }
        return roles.stream().collect(Collectors.toMap(SysRole::getId, Function.identity(), (a, b) -> a));
    }

    private void assertCanAssignRoles(LoginUser operator, Map<Long, SysRole> targetRoleMap) {
        if (operator == null || SecurityScopeUtils.isAdmin(operator)) {
            return;
        }
        boolean includesAdminRole = targetRoleMap.values().stream()
                .anyMatch(r -> RoleCode.ADMIN.equalsIgnoreCase(r.getRoleCode()));
        if (includesAdminRole) {
            throw new BusinessException(ResultCode.FORBIDDEN, "非系统管理员不允许分配 ADMIN 角色");
        }
        List<Long> targetRoleIds = targetRoleMap.keySet().stream().toList();
        if (targetRoleIds.isEmpty()) {
            return;
        }
        Set<Long> permIds = sysRolePermissionMapper.selectList(
                        new LambdaQueryWrapper<SysRolePermission>().in(SysRolePermission::getRoleId, targetRoleIds))
                .stream()
                .map(SysRolePermission::getPermissionId)
                .collect(Collectors.toSet());
        if (permIds.isEmpty()) {
            return;
        }
        Set<String> operatorPerms = operator.getPermissions() == null
                ? Collections.emptySet()
                : Set.copyOf(operator.getPermissions());
        List<SysPermission> targetPerms = sysPermissionMapper.selectList(
                new LambdaQueryWrapper<SysPermission>().in(SysPermission::getId, permIds));
        for (SysPermission perm : targetPerms) {
            if (!operatorPerms.contains(perm.getPermCode())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "不能分配包含超出自身权限范围的角色");
            }
        }
    }

    private LoginUser extractCurrentLoginUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser lu) {
            return lu;
        }
        return null;
    }

    private void bindUserRoles(Long userId, List<Long> roleIds) {
        LocalDateTime now = LocalDateTime.now();
        for (Long roleId : roleIds.stream().distinct().toList()) {
            SysUserRole rel = new SysUserRole();
            rel.setUserId(userId);
            rel.setRoleId(roleId);
            rel.setCreateTime(now);
            sysUserRoleMapper.insert(rel);
        }
    }

    private UserVO toUserVO(SysUser user,
                            Map<Long, String> communityMap,
                            Map<Long, SysRole> roleMap,
                            List<SysUserRole> userRoles) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRealName(user.getRealName());
        vo.setPhone(user.getPhone());
        vo.setGender(user.getGender());
        vo.setCommunityId(user.getCommunityId());
        vo.setCommunityName(user.getCommunityId() == null ? "全平台" : communityMap.getOrDefault(user.getCommunityId(), "-"));
        vo.setUserType(user.getUserType());
        vo.setStatus(user.getStatus());
        vo.setLastLoginTime(user.getLastLoginTime());
        vo.setCreateTime(user.getCreateTime());

        List<SysRole> roles = userRoles.stream()
                .map(ur -> roleMap.get(ur.getRoleId()))
                .filter(Objects::nonNull)
                .toList();
        vo.setRoleIds(roles.stream().map(SysRole::getId).toList());
        vo.setRoleCodes(roles.stream().map(SysRole::getRoleCode).toList());
        vo.setRoleNames(roles.stream().map(SysRole::getRoleName).toList());
        return vo;
    }
}
