package com.yilin.elderlycare.common.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 社区工作人员内部身份校验守卫：区分纯社工（调度管理）与绑定了服务人员档案的上门护理员
 */
@Component
@RequiredArgsConstructor
public class StaffIdentityGuard {

    private final ServiceStaffMapper serviceStaffMapper;

    /**
     * 权限隔离回退开关：默认开启，线上应急时置 false 可直接放行
     */
    @Value("${app.security.segregate-worker-permissions:true}")
    private boolean segregateWorkerPermissions = true;

    /**
     * 校验当前操作者具备社区调度/管理身份，拦截绑定了有效 service_staff 档案的上门服务人员
     */
    public void assertSchedulerOnly(LoginUser loginUser) {
        if (!segregateWorkerPermissions) {
            return;
        }
        if (loginUser == null || loginUser.getUserId() == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录状态已失效");
        }
        // 必须先校验 WORKER 身份再处理 AREA_ADMIN 放行，防止同时具备 AREA_ADMIN+WORKER 双角色账号绕过隔离
        if (loginUser.getRoles() != null && loginUser.getRoles().contains(RoleCode.WORKER)) {
            throw new BusinessException(ResultCode.FORBIDDEN,
                    "当前账号为上门服务人员，无权执行调度类操作，请联系社区管理员");
        }
        if (loginUser.getRoles() != null && loginUser.getRoles().contains(RoleCode.AREA_ADMIN)) {
            return;
        }
        // MyBatis-Plus 全局逻辑删除会自动拼接 deleted = 0，无需手动添加
        Long staffCount = serviceStaffMapper.selectCount(
                new LambdaQueryWrapper<ServiceStaff>()
                        .eq(ServiceStaff::getUserId, loginUser.getUserId()));
        if (staffCount != null && staffCount > 0) {
            throw new BusinessException(ResultCode.FORBIDDEN,
                    "当前账号为上门服务人员，无权执行调度类操作，请联系社区管理员");
        }
    }
}
