package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.system.dto.DashboardOverviewVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysOperationLog;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysOperationLogMapper;
import com.yilin.elderlycare.module.system.mapper.SysPermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserCommunityMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 区域概览看板聚合服务（全部数据来自真实数据库统计并限定当前操作者绑定社区范围）
 */
@Service
@RequiredArgsConstructor
public class SystemDashboardService {

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysUserCommunityMapper sysUserCommunityMapper;
    private final SysOperationLogMapper sysOperationLogMapper;

    public DashboardOverviewVO getOverview() {
        return getOverview(null);
    }

    public DashboardOverviewVO getOverview(LoginUser loginUser) {
        List<SysRole> roles = sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        long totalRoles = roles.size();
        long totalPermissions = sysPermissionMapper.selectCount(null);

        if (loginUser != null) {
            List<Long> visibleCommunities = SecurityScopeUtils.visibleCommunityIds(loginUser);
            if (visibleCommunities.isEmpty()) {
                List<DashboardOverviewVO.RoleDistributionItem> emptyDist = roles.stream()
                        .map(role -> DashboardOverviewVO.RoleDistributionItem.builder()
                                .roleCode(role.getRoleCode())
                                .roleName(role.getRoleName())
                                .count(0L)
                                .build())
                        .toList();
                return DashboardOverviewVO.builder()
                        .totalUsers(0L)
                        .activeUsers(0L)
                        .totalRoles(totalRoles)
                        .totalCommunities(0L)
                        .totalPermissions(totalPermissions)
                        .roleDistribution(emptyDist)
                        .recentLogs(Collections.emptyList())
                        .build();
            }

            long totalCommunities = communityInfoMapper.selectCount(
                    new LambdaQueryWrapper<CommunityInfo>().in(CommunityInfo::getId, visibleCommunities));

            Set<Long> candidateUserIds = new HashSet<>();
            sysUserMapper.selectList(
                            new LambdaQueryWrapper<SysUser>()
                                    .select(SysUser::getId)
                                    .in(SysUser::getCommunityId, visibleCommunities))
                    .forEach(u -> candidateUserIds.add(u.getId()));
            candidateUserIds.addAll(sysUserCommunityMapper.selectUserIdsByCommunityIds(visibleCommunities));
            if (loginUser.getUserId() != null) {
                candidateUserIds.add(loginUser.getUserId());
            }

            List<SysUser> scopedUsers = candidateUserIds.isEmpty()
                    ? Collections.emptyList()
                    : sysUserMapper.selectByIds(candidateUserIds);
            Set<Long> validUserIds = scopedUsers.stream().map(SysUser::getId).collect(Collectors.toSet());

            long totalUsers = scopedUsers.size();
            long activeUsers = scopedUsers.stream()
                    .filter(u -> Integer.valueOf(1).equals(u.getStatus()))
                    .count();

            Map<Long, Long> roleCountMap = new HashMap<>();
            if (!validUserIds.isEmpty()) {
                for (SysUserRole ur : sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getUserId, validUserIds))) {
                    roleCountMap.merge(ur.getRoleId(), 1L, Long::sum);
                }
            }

            List<DashboardOverviewVO.RoleDistributionItem> roleDistribution = roles.stream()
                    .map(role -> DashboardOverviewVO.RoleDistributionItem.builder()
                            .roleCode(role.getRoleCode())
                            .roleName(role.getRoleName())
                            .count(roleCountMap.getOrDefault(role.getId(), 0L))
                            .build())
                    .toList();

            List<DashboardOverviewVO.RecentLogItem> recentLogs = validUserIds.isEmpty()
                    ? Collections.emptyList()
                    : sysOperationLogMapper.selectList(
                                    new LambdaQueryWrapper<SysOperationLog>()
                                            .in(SysOperationLog::getUserId, validUserIds)
                                            .orderByDesc(SysOperationLog::getId)
                                            .last("LIMIT 8"))
                            .stream()
                            .map(log -> DashboardOverviewVO.RecentLogItem.builder()
                                    .id(log.getId())
                                    .username(log.getUsername())
                                    .module(log.getModule())
                                    .action(log.getAction())
                                    .requestMethod(log.getRequestMethod())
                                    .requestUri(log.getRequestUri())
                                    .costMs(log.getCostMs())
                                    .success(log.getSuccess())
                                    .createTime(log.getCreateTime())
                                    .build())
                            .toList();

            return DashboardOverviewVO.builder()
                    .totalUsers(totalUsers)
                    .activeUsers(activeUsers)
                    .totalRoles(totalRoles)
                    .totalCommunities(totalCommunities)
                    .totalPermissions(totalPermissions)
                    .roleDistribution(roleDistribution)
                    .recentLogs(recentLogs)
                    .build();
        }

        long totalUsers = sysUserMapper.selectCount(null);
        long activeUsers = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getStatus, 1));
        long totalCommunities = communityInfoMapper.selectCount(null);

        Map<Long, Long> roleCountMap = new HashMap<>();
        for (Map<String, Object> row : sysUserRoleMapper.countUsersByRole()) {
            Object roleIdObj = row.get("roleId");
            Object countObj = row.get("userCount");
            if (roleIdObj instanceof Number rId && countObj instanceof Number cnt) {
                roleCountMap.put(rId.longValue(), cnt.longValue());
            }
        }

        List<DashboardOverviewVO.RoleDistributionItem> roleDistribution = roles.stream()
                .map(role -> DashboardOverviewVO.RoleDistributionItem.builder()
                        .roleCode(role.getRoleCode())
                        .roleName(role.getRoleName())
                        .count(roleCountMap.getOrDefault(role.getId(), 0L))
                        .build())
                .toList();

        List<DashboardOverviewVO.RecentLogItem> recentLogs = sysOperationLogMapper.selectList(
                        new LambdaQueryWrapper<SysOperationLog>()
                                .orderByDesc(SysOperationLog::getId)
                                .last("LIMIT 8"))
                .stream()
                .map(log -> DashboardOverviewVO.RecentLogItem.builder()
                        .id(log.getId())
                        .username(log.getUsername())
                        .module(log.getModule())
                        .action(log.getAction())
                        .requestMethod(log.getRequestMethod())
                        .requestUri(log.getRequestUri())
                        .costMs(log.getCostMs())
                        .success(log.getSuccess())
                        .createTime(log.getCreateTime())
                        .build())
                .toList();

        return DashboardOverviewVO.builder()
                .totalUsers(totalUsers)
                .activeUsers(activeUsers)
                .totalRoles(totalRoles)
                .totalCommunities(totalCommunities)
                .totalPermissions(totalPermissions)
                .roleDistribution(roleDistribution)
                .recentLogs(recentLogs)
                .build();
    }
}
