package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import com.yilin.elderlycare.module.order.mapper.OrderDispatchMapper;
import com.yilin.elderlycare.module.staff.entity.ServiceStaff;
import com.yilin.elderlycare.module.staff.mapper.ServiceStaffMapper;
import com.yilin.elderlycare.module.staff.mapper.StaffScheduleMapper;
import com.yilin.elderlycare.module.system.dto.UserCreateRequest;
import com.yilin.elderlycare.module.system.dto.UserUpdateRequest;
import com.yilin.elderlycare.module.system.dto.UserVO;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysPermission;
import com.yilin.elderlycare.module.system.entity.SysRole;
import com.yilin.elderlycare.module.system.entity.SysRolePermission;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.entity.SysUserCommunity;
import com.yilin.elderlycare.module.system.entity.SysUserRole;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysPermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysRoleMapper;
import com.yilin.elderlycare.module.system.mapper.SysRolePermissionMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserCommunityMapper;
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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 用户管理业务服务（含 AREA_ADMIN / DISPATCHER 上下级可见与可管理层级校验）
 */
@Service
@RequiredArgsConstructor
public class SysUserService {

    private static final Pattern PASSWORD_STRENGTH_PATTERN = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)\\S{8,32}$");
    private static final Set<String> VALID_USER_TYPES = Set.of(
            RoleCode.AREA_ADMIN,
            RoleCode.DISPATCHER,
            RoleCode.WORKER,
            RoleCode.ELDER,
            RoleCode.FAMILY
    );
    private static final Set<String> DISPATCHER_ALLOWED_ROLES = Set.of(
            RoleCode.WORKER,
            RoleCode.ELDER,
            RoleCode.FAMILY
    );
    private static final Set<String> PRIVILEGED_ADMIN_ROLES = Set.of(
            RoleCode.AREA_ADMIN,
            RoleCode.DISPATCHER
    );

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserCommunityMapper sysUserCommunityMapper;
    private final ServiceStaffMapper serviceStaffMapper;
    private final ElderProfileMapper elderProfileMapper;
    private final OrderDispatchMapper orderDispatchMapper;
    private final StaffScheduleMapper staffScheduleMapper;
    private final PasswordEncoder passwordEncoder;

    public PageResult<UserVO> pageUsers(long pageNum, long pageSize, String keyword, Integer status, String roleCode) {
        return pageUsers(pageNum, pageSize, keyword, status, roleCode, null, extractCurrentLoginUser());
    }

    public PageResult<UserVO> pageUsers(long pageNum, long pageSize, String keyword, Integer status, String roleCode,
                                        LoginUser operator) {
        return pageUsers(pageNum, pageSize, keyword, status, roleCode, null, operator);
    }

    public PageResult<UserVO> pageUsers(long pageNum, long pageSize, String keyword, Integer status, String roleCode,
                                        Long communityId, LoginUser operator) {
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<>();
        if (operator != null) {
            if (SecurityScopeUtils.isAreaAdmin(operator)) {
                List<Long> visibleIds = SecurityScopeUtils.visibleCommunityIds(operator);
                if (visibleIds.isEmpty()) {
                    return new PageResult<>(0, pageNum, pageSize, Collections.emptyList());
                }
                if (communityId != null) {
                    SecurityScopeUtils.assertCommunityAllowed(operator, communityId);
                    wrapper.eq(SysUser::getCommunityId, communityId);
                } else {
                    List<Long> areaUserIds = sysUserCommunityMapper.selectUserIdsByCommunityIds(visibleIds);
                    wrapper.and(w -> {
                        w.in(SysUser::getCommunityId, visibleIds);
                        if (!areaUserIds.isEmpty()) {
                            w.or().in(SysUser::getId, areaUserIds);
                        }
                    });
                }
            } else if (SecurityScopeUtils.isDispatcher(operator)) {
                Long ownCommId = SecurityScopeUtils.requireDispatcherCommunityId(operator);
                // DISPATCHER 强制锁定本社区且排除自身与上级/平级管理角色，忽略外部传入的 communityId
                wrapper.eq(SysUser::getCommunityId, ownCommId);
                wrapper.ne(SysUser::getId, operator.getUserId());
                if (StringUtils.hasText(roleCode) && !DISPATCHER_ALLOWED_ROLES.contains(roleCode.trim())) {
                    return new PageResult<>(0, pageNum, pageSize, Collections.emptyList());
                }
                Set<Long> allowedMemberUserIds = resolvePureMemberUserIds();
                if (allowedMemberUserIds.isEmpty()) {
                    return new PageResult<>(0, pageNum, pageSize, Collections.emptyList());
                }
                wrapper.in(SysUser::getId, allowedMemberUserIds);
            } else {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看用户列表");
            }
        }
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
        return getUserDetail(id, extractCurrentLoginUser());
    }

    public UserVO getUserDetail(Long id, LoginUser operator) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        assertCanViewUser(operator, user);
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

        Map<Long, SysRole> targetRoleMap = validateSingleRoleExists(request.getRoleIds());
        SysRole targetRole = targetRoleMap.values().iterator().next();
        assertCanCreateUser(operator, targetRole, request.getCommunityId());
        validateCommunityExists(request.getCommunityId());
        assertCanAssignRoles(operator, targetRoleMap);
        String userType = validateUserType(request.getUserType());
        if (!targetRole.getRoleCode().equals(userType)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "账号业务分类必须与所选角色一致");
        }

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
        if (Objects.equals(id, operatorUserId)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不能修改当前正在使用的账号");
        }
        assertCanManageUser(operator, user);
        if ("admin".equalsIgnoreCase(user.getUsername()) && Integer.valueOf(0).equals(request.getStatus())) {
            throw new BusinessException("内置区域管理员账号不允许禁用");
        }

        Map<Long, SysRole> targetRoleMap = validateSingleRoleExists(request.getRoleIds());
        SysRole nextRole = targetRoleMap.values().iterator().next();
        assertCanCreateUser(operator, nextRole, request.getCommunityId());
        validateCommunityExists(request.getCommunityId());
        assertCanAssignRoles(operator, targetRoleMap);
        String userType = validateUserType(request.getUserType());
        if (!nextRole.getRoleCode().equals(userType)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "账号业务分类必须与所选角色一致");
        }

        List<String> oldRoleCodes = sysUserMapper.selectRoleCodesByUserId(id);
        Long oldCommunityId = user.getCommunityId();
        boolean roleChanged = !Objects.equals(new HashSet<>(oldRoleCodes), Set.of(nextRole.getRoleCode()));
        boolean communityChanged = !Objects.equals(oldCommunityId, request.getCommunityId());

        // 若账号已绑定服务人员或老人档案，禁止直接跨角色变更或越过档案页修改社区，防割裂
        ServiceStaff boundStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>().eq(ServiceStaff::getUserId, id).last("LIMIT 1"));
        if (boundStaff != null) {
            if (!RoleCode.WORKER.equals(nextRole.getRoleCode())) {
                throw new BusinessException(ResultCode.CONFLICT, "该账号已绑定服务人员档案，无法变更角色");
            }
            if (communityChanged) {
                throw new BusinessException(ResultCode.CONFLICT, "该账号已绑定服务人员档案，请通过服务人员管理页跨社区调岗");
            }
        }
        ElderProfile boundElder = elderProfileMapper.selectOne(
                new LambdaQueryWrapper<ElderProfile>().eq(ElderProfile::getUserId, id).last("LIMIT 1"));
        if (boundElder != null) {
            if (!RoleCode.ELDER.equals(nextRole.getRoleCode())) {
                throw new BusinessException(ResultCode.CONFLICT, "该账号已绑定老人档案，无法变更角色");
            }
            if (communityChanged) {
                throw new BusinessException(ResultCode.CONFLICT, "该账号已绑定老人档案，请通过老人档案管理页跨社区迁移");
            }
        }

        boolean revokeExistingSessions = roleChanged || communityChanged;
        if (request.getStatus() != null && Integer.valueOf(0).equals(request.getStatus())) {
            revokeExistingSessions = true;
        }
        String newPasswordHash = null;
        if (StringUtils.hasText(request.getPassword())) {
            if (!PASSWORD_STRENGTH_PATTERN.matcher(request.getPassword()).matches()) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "重置密码需为8-32位且同时包含字母和数字");
            }
            newPasswordHash = passwordEncoder.encode(request.getPassword());
            revokeExistingSessions = true;
        }

        String phoneOrNull = StringUtils.hasText(request.getPhone()) ? request.getPhone().trim() : null;
        int nextVersion = revokeExistingSessions
                ? (user.getTokenVersion() != null ? user.getTokenVersion() : 0) + 1
                : (user.getTokenVersion() != null ? user.getTokenVersion() : 0);

        // 使用 LambdaUpdateWrapper 显式更新含可置空字段（phone/communityId），避免 updateById 忽略 null
        LambdaUpdateWrapper<SysUser> updateWrapper = new LambdaUpdateWrapper<SysUser>()
                .eq(SysUser::getId, id)
                .set(SysUser::getRealName, request.getRealName().trim())
                .set(SysUser::getPhone, phoneOrNull)
                .set(SysUser::getGender, request.getGender() != null ? request.getGender() : 0)
                .set(SysUser::getCommunityId, request.getCommunityId())
                .set(SysUser::getUserType, userType)
                .set(request.getStatus() != null, SysUser::getStatus, request.getStatus())
                .set(newPasswordHash != null, SysUser::getPasswordHash, newPasswordHash)
                .set(revokeExistingSessions, SysUser::getTokenVersion, nextVersion)
                .set(SysUser::getUpdateTime, LocalDateTime.now());
        sysUserMapper.update(null, updateWrapper);

        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        bindUserRoles(id, request.getRoleIds());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status, Long operatorUserId) {
        updateStatus(id, status, operatorUserId, extractCurrentLoginUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateStatus(Long id, Integer status, Long operatorUserId, LoginUser operator) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if (Objects.equals(id, operatorUserId)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不能修改当前登录账号状态");
        }
        if ("admin".equalsIgnoreCase(user.getUsername()) && Integer.valueOf(0).equals(status)) {
            throw new BusinessException("内置区域管理员账号不允许禁用");
        }
        assertCanManageUser(operator, user);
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
        deleteUser(id, operatorUserId, extractCurrentLoginUser());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id, Long operatorUserId, LoginUser operator) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用户不存在");
        }
        if ("admin".equalsIgnoreCase(user.getUsername())) {
            throw new BusinessException("内置区域管理员账号不允许删除");
        }
        if (Objects.equals(id, operatorUserId)) {
            throw new BusinessException("不能删除当前登录账号");
        }
        assertCanManageUser(operator, user);

        ServiceStaff boundStaff = serviceStaffMapper.selectOne(
                new LambdaQueryWrapper<ServiceStaff>().eq(ServiceStaff::getUserId, id).last("LIMIT 1"));
        if (boundStaff != null) {
            long pendingDispatch = orderDispatchMapper.selectCount(
                    new LambdaQueryWrapper<OrderDispatch>()
                            .eq(OrderDispatch::getStaffId, boundStaff.getId())
                            .eq(OrderDispatch::getDispatchStatus, "PENDING_ACCEPT"));
            if (pendingDispatch > 0
                    || orderDispatchMapper.countActiveAcceptedDispatchesByStaffId(boundStaff.getId()) > 0
                    || staffScheduleMapper.countFutureBookedSchedules(boundStaff.getId(), LocalDate.now()) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该账号关联的服务人员仍有待接单、在途订单或已占单排班，无法删除账号");
            }
        }

        ElderProfile boundElder = elderProfileMapper.selectOne(
                new LambdaQueryWrapper<ElderProfile>().eq(ElderProfile::getUserId, id).last("LIMIT 1"));
        if (boundElder != null && elderProfileMapper.countActiveOrdersByElderId(boundElder.getId()) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该账号关联的老人档案存在进行中的服务订单，无法删除账号");
        }

        // 无在途业务时清理关联档案的 user_id 及多社区绑定，消除孤儿外键与索引占用
        LocalDateTime now = LocalDateTime.now();
        if (boundStaff != null) {
            serviceStaffMapper.update(null, new LambdaUpdateWrapper<ServiceStaff>()
                    .eq(ServiceStaff::getId, boundStaff.getId())
                    .set(ServiceStaff::getUserId, null)
                    .set(ServiceStaff::getUpdateTime, now));
        }
        if (boundElder != null) {
            elderProfileMapper.update(null, new LambdaUpdateWrapper<ElderProfile>()
                    .eq(ElderProfile::getId, boundElder.getId())
                    .set(ElderProfile::getUserId, null)
                    .set(ElderProfile::getUpdateTime, now));
        }
        sysUserCommunityMapper.delete(new LambdaQueryWrapper<SysUserCommunity>().eq(SysUserCommunity::getUserId, id));
        sysUserRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, id));
        sysUserMapper.deleteById(id);
    }

    private void validateCommunityExists(Long communityId) {
        if (communityId != null && communityInfoMapper.selectById(communityId) == null) {
            throw new BusinessException("所选社区不存在");
        }
    }

    private Set<Long> resolvePureMemberUserIds() {
        List<SysRole> allRoles = sysRoleMapper.selectList(null);
        List<Long> allowedRoleIds = allRoles.stream()
                .filter(r -> DISPATCHER_ALLOWED_ROLES.contains(r.getRoleCode()))
                .map(SysRole::getId)
                .toList();
        if (allowedRoleIds.isEmpty()) {
            return Collections.emptySet();
        }
        Set<Long> memberIds = sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getRoleId, allowedRoleIds))
                .stream()
                .map(SysUserRole::getUserId)
                .collect(Collectors.toCollection(HashSet::new));
        List<Long> privilegedRoleIds = allRoles.stream()
                .filter(r -> PRIVILEGED_ADMIN_ROLES.contains(r.getRoleCode()))
                .map(SysRole::getId)
                .toList();
        if (!privilegedRoleIds.isEmpty()) {
            Set<Long> privilegedUserIds = sysUserRoleMapper.selectList(
                            new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getRoleId, privilegedRoleIds))
                    .stream()
                    .map(SysUserRole::getUserId)
                    .collect(Collectors.toSet());
            memberIds.removeAll(privilegedUserIds);
        }
        return memberIds;
    }

    private void assertCanViewUser(LoginUser operator, SysUser targetUser) {
        if (operator == null) {
            return;
        }
        if (SecurityScopeUtils.isAreaAdmin(operator)) {
            assertUserInAreaScope(operator, targetUser);
            return;
        }
        if (SecurityScopeUtils.isDispatcher(operator)) {
            Long ownCommId = SecurityScopeUtils.requireDispatcherCommunityId(operator);
            if (!Objects.equals(targetUser.getCommunityId(), ownCommId)
                    || Objects.equals(targetUser.getId(), operator.getUserId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看其他社区或当前登录用户信息");
            }
            List<String> targetRoles = sysUserMapper.selectRoleCodesByUserId(targetUser.getId());
            if (targetRoles.isEmpty() || !DISPATCHER_ALLOWED_ROLES.containsAll(targetRoles)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权查看管理员或调度员账号信息");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权查看用户详情");
    }

    private void assertCanCreateUser(LoginUser operator, SysRole targetRole, Long targetCommunityId) {
        if (operator == null) {
            return;
        }
        String roleCode = targetRole.getRoleCode();
        if (SecurityScopeUtils.isAreaAdmin(operator)) {
            if (!RoleCode.DISPATCHER.equals(roleCode)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "区域管理员仅可创建或维护社区调度员账号");
            }
            if (targetCommunityId == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "社区调度员必须所属一个已绑定社区");
            }
            SecurityScopeUtils.assertCommunityAllowed(operator, targetCommunityId);
            return;
        }
        if (SecurityScopeUtils.isDispatcher(operator)) {
            if (!DISPATCHER_ALLOWED_ROLES.contains(roleCode)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "社区调度员仅可创建或维护服务人员、老人或家属账号");
            }
            Long ownCommId = SecurityScopeUtils.requireDispatcherCommunityId(operator);
            if (!Objects.equals(targetCommunityId, ownCommId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "社区调度员仅可在所属本社区内创建或调整成员");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "当前角色无权创建或维护用户账号");
    }

    private void assertCanManageUser(LoginUser operator, SysUser targetUser) {
        if (operator == null) {
            return;
        }
        List<String> targetRoles = sysUserMapper.selectRoleCodesByUserId(targetUser.getId());
        if (SecurityScopeUtils.isAreaAdmin(operator)) {
            if (!targetRoles.contains(RoleCode.DISPATCHER)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "区域管理员仅可管理社区调度员账号");
            }
            SecurityScopeUtils.assertCommunityAllowed(operator, targetUser.getCommunityId());
            return;
        }
        if (SecurityScopeUtils.isDispatcher(operator)) {
            Long ownCommId = SecurityScopeUtils.requireDispatcherCommunityId(operator);
            if (!Objects.equals(targetUser.getCommunityId(), ownCommId)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区成员账号");
            }
            if (targetRoles.isEmpty() || !DISPATCHER_ALLOWED_ROLES.containsAll(targetRoles)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权修改或删除管理员及调度员账号");
            }
            return;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "当前角色无权管理用户账号");
    }

    private Map<Long, SysRole> validateSingleRoleExists(List<Long> roleIds) {
        if (CollectionUtils.isEmpty(roleIds)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请至少选择一个角色");
        }
        if (roleIds.size() != 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "每个账号仅允许分配单个角色");
        }
        return validateRolesExist(roleIds);
    }

    private String validateUserType(String rawUserType) {
        String normalized = rawUserType != null ? rawUserType.trim() : "";
        if (!VALID_USER_TYPES.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "不支持的账号业务分类，请选择 AREA_ADMIN/DISPATCHER/WORKER/ELDER/FAMILY");
        }
        return normalized;
    }

    private void assertUserInAreaScope(LoginUser operator, SysUser targetUser) {
        if (operator == null || !SecurityScopeUtils.isAreaAdmin(operator)) {
            return;
        }
        List<Long> visibleIds = SecurityScopeUtils.visibleCommunityIds(operator);
        if (visibleIds.isEmpty()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问其他社区用户");
        }
        if (targetUser.getCommunityId() != null && visibleIds.contains(targetUser.getCommunityId())) {
            return;
        }
        List<Long> targetBound = sysUserCommunityMapper.selectCommunityIdsByUserId(targetUser.getId());
        boolean intersects = targetBound.stream().anyMatch(visibleIds::contains);
        if (!intersects) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问其他社区用户");
        }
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
        if (operator == null || SecurityScopeUtils.isAreaAdmin(operator)) {
            return;
        }
        boolean includesAreaAdminRole = targetRoleMap.values().stream()
                .anyMatch(r -> RoleCode.AREA_ADMIN.equalsIgnoreCase(r.getRoleCode()));
        if (includesAreaAdminRole) {
            throw new BusinessException(ResultCode.FORBIDDEN, "非区域管理员不允许分配 AREA_ADMIN 角色");
        }
        if (SecurityScopeUtils.isDispatcher(operator)) {
            // 调度员为本社区新建/维护服务人员与居民账号时，允许分配 WORKER/ELDER/FAMILY（其移动端业务权限与调度员管理权限互不覆盖）
            boolean allAllowed = targetRoleMap.values().stream()
                    .allMatch(r -> DISPATCHER_ALLOWED_ROLES.contains(r.getRoleCode()));
            if (!allAllowed) {
                throw new BusinessException(ResultCode.FORBIDDEN, "社区调度员仅允许分配服务人员、老人及家属角色");
            }
            return;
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
        vo.setCommunityName(user.getCommunityId() == null ? "区域管理（多社区）" : communityMap.getOrDefault(user.getCommunityId(), "-"));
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
