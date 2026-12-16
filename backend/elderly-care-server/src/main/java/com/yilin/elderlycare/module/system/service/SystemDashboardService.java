package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.module.system.dto.DashboardOverviewVO;
import com.yilin.elderlycare.module.system.entity.SysOperationLog;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysOperationLogMapper;
import com.yilin.elderlycare.module.system.mapper.SysPermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserRoleMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 第一阶段系统看板聚合服务（全部数据来自真实数据库统计）
 */
@Service
@RequiredArgsConstructor
public class SystemDashboardService {

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysOperationLogMapper sysOperationLogMapper;

    public DashboardOverviewVO getOverview() {
        long totalUsers = sysUserMapper.selectCount(null);
        long activeUsers = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getStatus, 1));
        long totalRoles = sysRoleMapper.selectCount(null);
        long totalCommunities = communityInfoMapper.selectCount(null);
        long totalPermissions = sysPermissionMapper.selectCount(null);

        List<SysRole> roles = sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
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
