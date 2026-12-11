package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.system.dto.UserCreateRequest;
import com.yilin.elderlycare.module.system.dto.UserUpdateRequest;
import com.yilin.elderlycare.module.system.dto.UserVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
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
import java.util.stream.Collectors;

/**
 * 用户管理业务服务
 */
@Service
@RequiredArgsConstructor
public class SysUserService {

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
        String username = request.getUsername().trim();
        Long exists = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
        if (exists > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "登录账号已存在");
        }

        validateCommunityExists(request.getCommunityId());
        validateRolesExist(request.getRoleIds());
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
        sysUserMapper.insert(user);

        bindUserRoles(user.getId(), request.getRoleIds());
        return user.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUser(Long id, UserUpdateRequest request, Long operatorUserId) {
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
        validateRolesExist(request.getRoleIds());
        String userType = validateUserType(request.getUserType());

        user.setRealName(request.getRealName().trim());
        user.setPhone(StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null);
        user.setGender(request.getGender() != null ? request.getGender() : 0);
        user.setCommunityId(request.getCommunityId());
        user.setUserType(userType);
        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }
        if (StringUtils.hasText(request.getPassword())) {
            user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        }
        sysUserMapper.updateById(user);

        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        bindUserRoles(id, request.getRoleIds());
    }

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

    private void validateRolesExist(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            throw new BusinessException("请至少选择一个角色");
        }
        List<Long> distinctIds = roleIds.stream().distinct().toList();
        Long count = sysRoleMapper.selectCount(new LambdaQueryWrapper<SysRole>().in(SysRole::getId, distinctIds));
        if (count != distinctIds.size()) {
            throw new BusinessException("包含不存在的角色ID");
        }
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
