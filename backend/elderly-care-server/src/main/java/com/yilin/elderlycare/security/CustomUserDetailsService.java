package com.yilin.elderlycare.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserCommunityMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * 从真实数据库加载用户及其 RBAC 角色与权限列表
 */
@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final SysUserMapper sysUserMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserCommunityMapper sysUserCommunityMapper;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getUsername, username)
                        .last("LIMIT 1"));
        if (user == null) {
            throw new UsernameNotFoundException("用户不存在: " + username);
        }

        List<String> roles = sysUserMapper.selectRoleCodesByUserId(user.getId());
        List<String> permissions = sysUserMapper.selectPermissionCodesByUserId(user.getId());
        List<Long> boundCommunityIds = roles != null && roles.contains(RoleCode.AREA_ADMIN)
                ? sysUserCommunityMapper.selectCommunityIdsByUserId(user.getId())
                : Collections.emptyList();

        String communityName = roles != null && roles.contains(RoleCode.AREA_ADMIN)
                ? "区域管理(" + boundCommunityIds.size() + "个社区)"
                : "";
        if (user.getCommunityId() != null) {
            CommunityInfo community = communityInfoMapper.selectById(user.getCommunityId());
            if (community != null) {
                communityName = community.getCommunityName();
            }
        }

        return new LoginUser(
                user.getId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getRealName(),
                user.getPhone(),
                user.getCommunityId(),
                communityName,
                user.getUserType(),
                Integer.valueOf(1).equals(user.getStatus()),
                user.getTokenVersion() != null ? user.getTokenVersion() : 0,
                roles,
                permissions,
                boundCommunityIds
        );
    }
}
