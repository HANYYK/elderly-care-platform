package com.yilin.elderlycare.common.security;

import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.security.LoginUser;

/**
 * 角色归属与社区数据隔离通用判断工具
 */
public final class SecurityScopeUtils {

    private SecurityScopeUtils() {
    }

    public static boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }

    public static boolean isAdmin(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.ADMIN);
    }

    public static boolean isDispatcher(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.DISPATCHER);
    }

    public static boolean isWorker(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.WORKER);
    }

    public static Long requireDispatcherCommunityId(LoginUser loginUser) {
        if (loginUser == null || loginUser.getCommunityId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前调度员未绑定所属社区");
        }
        return loginUser.getCommunityId();
    }
}
