package com.yilin.elderlycare.module.system.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 第一阶段系统管理看板概览数据（全部基于真实数据库聚合）
 */
@Data
@Builder
public class DashboardOverviewVO {

    private long totalUsers;
    private long activeUsers;
    private long totalRoles;
    private long totalCommunities;
    private long totalPermissions;
    private List<RoleDistributionItem> roleDistribution;
    private List<RecentLogItem> recentLogs;

    @Data
    @Builder
    public static class RoleDistributionItem {
        private String roleCode;
        private String roleName;
        private long count;
    }

    @Data
    @Builder
    public static class RecentLogItem {
        private Long id;
        private String username;
        private String module;
        private String action;
        private String requestMethod;
        private String requestUri;
        private Long costMs;
        private Integer success;
        private LocalDateTime createTime;
    }
}
