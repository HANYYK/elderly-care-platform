package com.yilin.elderlycare.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.security.LoginUser;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 角色归属与社区数据隔离通用判断工具（禁止以 null 代表“全平台”）
 */
public final class SecurityScopeUtils {

    private SecurityScopeUtils() {
    }

    public static boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }

    public static boolean isAreaAdmin(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.AREA_ADMIN);
    }

    public static boolean isDispatcher(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.DISPATCHER);
    }

    public static boolean isWorker(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.WORKER);
    }

    /**
     * 判断是否为平台内置区域管理员（仅内置 admin 账号允许维护全平台通用服务项目与全局技能字典）
     */
    public static boolean isBuiltinAdmin(LoginUser loginUser) {
        return isAreaAdmin(loginUser)
                && loginUser.getUsername() != null
                && "admin".equalsIgnoreCase(loginUser.getUsername());
    }

    /**
     * 获取当前管理角色可见的社区 ID 列表；为空代表无可见社区，绝不返回 null
     */
    public static List<Long> visibleCommunityIds(LoginUser loginUser) {
        if (loginUser == null) {
            return Collections.emptyList();
        }
        if (isAreaAdmin(loginUser)) {
            List<Long> bound = loginUser.getBoundCommunityIds();
            if (bound == null || bound.isEmpty()) {
                return Collections.emptyList();
            }
            return bound.stream().filter(Objects::nonNull).distinct().toList();
        }
        if (isDispatcher(loginUser)) {
            return loginUser.getCommunityId() != null
                    ? List.of(loginUser.getCommunityId())
                    : Collections.emptyList();
        }
        return Collections.emptyList();
    }

    /**
     * 校验目标社区是否在当前操作者可见范围内
     */
    public static void assertCommunityAllowed(LoginUser loginUser, Long communityId) {
        if (communityId == null || !visibleCommunityIds(loginUser).contains(communityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问该社区数据");
        }
    }

    /**
     * 按登录角色向 MyBatis-Plus 条件构造器追加社区范围过滤（集合为空恒为 1 = 0）
     */
    public static <T> void applyCommunityScope(LambdaQueryWrapper<T> wrapper,
                                               LoginUser loginUser,
                                               SFunction<T, Long> column) {
        applyCommunityScope(wrapper, visibleCommunityIds(loginUser), column);
    }

    /**
     * 按指定社区集合向 MyBatis-Plus 条件构造器追加范围过滤（集合为空恒为 1 = 0）
     */
    public static <T> void applyCommunityScope(LambdaQueryWrapper<T> wrapper,
                                               List<Long> communityIds,
                                               SFunction<T, Long> column) {
        if (communityIds == null || communityIds.isEmpty()) {
            wrapper.apply("1 = 0");
            return;
        }
        if (communityIds.size() == 1) {
            wrapper.eq(column, communityIds.get(0));
            return;
        }
        wrapper.in(column, communityIds);
    }

    public static Long requireDispatcherCommunityId(LoginUser loginUser) {
        if (loginUser == null || loginUser.getCommunityId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前调度员未绑定所属社区");
        }
        return loginUser.getCommunityId();
    }
}
