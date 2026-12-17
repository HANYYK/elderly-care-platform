package com.yilin.elderlycare.module.elder.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.dto.FamilyBindQueryRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyBindRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyBindReviewRequest;
import com.yilin.elderlycare.module.elder.dto.FamilyRelationVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.entity.FamilyRelation;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.elder.mapper.FamilyRelationMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 家属绑定关系申请、审核与解绑业务服务
 */
@Service
@RequiredArgsConstructor
public class FamilyRelationService {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    private static final Set<String> VALID_RELATION_TYPES = Set.of("SON", "DAUGHTER", "SPOUSE", "OTHER");
    private static final Set<String> VALID_BIND_STATUSES = Set.of(STATUS_PENDING, STATUS_APPROVED, STATUS_REJECTED);

    private final FamilyRelationMapper familyRelationMapper;
    private final ElderProfileMapper elderProfileMapper;
    private final SysUserMapper sysUserMapper;
    private final CommunityInfoMapper communityInfoMapper;

    /**
     * 家属提交绑定申请（仅接收 elderCode 避免盲试 elderId）
     */
    @Transactional(rollbackFor = Exception.class)
    public Long applyBinding(FamilyBindRequest request, LoginUser loginUser) {
        if (!hasRole(loginUser, RoleCode.FAMILY)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅家属用户可提交绑定申请");
        }

        String relationType = request.getRelationType().trim();
        if (!VALID_RELATION_TYPES.contains(relationType)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的亲属关系类型");
        }

        int isPrimary = request.getIsPrimary() == null ? 0 : request.getIsPrimary();
        if (isPrimary != 0 && isPrimary != 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "第一联系人标识仅支持0或1");
        }

        String elderCode = request.getElderCode().trim();
        ElderProfile elder = elderProfileMapper.selectOne(
                new LambdaQueryWrapper<ElderProfile>()
                        .eq(ElderProfile::getElderCode, elderCode)
                        .last("LIMIT 1"));
        if (elder == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "未找到对应档案编号的老人信息");
        }

        // 防止本人账号将自己绑定为家属
        if (Objects.equals(elder.getUserId(), loginUser.getUserId())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "不能将本人账号绑定为家属");
        }

        // 已存在未删除记录时：被驳回的记录允许原位重新发起申请，PENDING/APPROVED 拒绝重复提交
        FamilyRelation existing = familyRelationMapper.selectOne(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getElderId, elder.getId())
                        .eq(FamilyRelation::getFamilyUserId, loginUser.getUserId())
                        .last("LIMIT 1"));
        if (existing != null) {
            if (STATUS_REJECTED.equals(existing.getBindStatus())) {
                int updated = familyRelationMapper.reapplyRejectedRelation(existing.getId(), relationType, isPrimary);
                if (updated == 0) {
                    throw new BusinessException(ResultCode.CONFLICT, "绑定状态已变更，请刷新后重试");
                }
                return existing.getId();
            }
            throw new BusinessException(ResultCode.CONFLICT, "已提交过绑定申请");
        }

        // 若此前已解除绑定（逻辑删除），复激活该行避免触发 (elder_id, family_user_id) 物理唯一键冲突
        Long deletedId = familyRelationMapper.selectDeletedIdByElderAndFamily(elder.getId(), loginUser.getUserId());
        if (deletedId != null) {
            familyRelationMapper.reactivateDeletedRelation(deletedId, relationType, isPrimary);
            return deletedId;
        }

        FamilyRelation entity = new FamilyRelation();
        entity.setElderId(elder.getId());
        entity.setFamilyUserId(loginUser.getUserId());
        entity.setRelationType(relationType);
        entity.setIsPrimary(isPrimary);
        entity.setBindStatus(STATUS_PENDING);

        try {
            familyRelationMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "已提交过绑定申请");
        }
        return entity.getId();
    }

    /**
     * 管理端分页查询家属绑定申请（DISPATCHER 仅本社区、AREA_ADMIN 仅绑定社区集合）
     */
    public PageResult<FamilyRelationVO> pageBindings(FamilyBindQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        boolean isAreaAdmin = hasRole(loginUser, RoleCode.AREA_ADMIN);
        boolean isDispatcher = hasRole(loginUser, RoleCode.DISPATCHER);
        if (!isAreaAdmin && !isDispatcher) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看家属绑定申请列表");
        }

        List<Long> communityScope;
        if (isAreaAdmin) {
            if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                communityScope = List.of(query.getCommunityId());
            } else {
                communityScope = SecurityScopeUtils.visibleCommunityIds(loginUser);
            }
        } else {
            communityScope = List.of(requireStaffCommunityId(loginUser));
        }

        if (StringUtils.hasText(query.getBindStatus())) {
            String status = query.getBindStatus().trim();
            if (!VALID_BIND_STATUSES.contains(status)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不支持的绑定状态筛选值");
            }
        }

        if (communityScope.isEmpty()) {
            return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
        }

        LambdaQueryWrapper<FamilyRelation> wrapper = new LambdaQueryWrapper<>();

        // 按可见社区集合限定所属老人集合，保证无法越权看到其他社区申请
        String communityInSql = communityScope.stream().map(String::valueOf).collect(Collectors.joining(","));
        wrapper.apply(
                "EXISTS (SELECT 1 FROM elder_profile ep WHERE ep.id = family_relation.elder_id AND ep.deleted = 0 AND ep.community_id IN (" + communityInSql + "))");

        if (StringUtils.hasText(query.getBindStatus())) {
            wrapper.eq(FamilyRelation::getBindStatus, query.getBindStatus().trim());
        }

        if (StringUtils.hasText(query.getKeyword())) {
            String likeKw = "%" + query.getKeyword().trim() + "%";
            wrapper.and(w -> w.apply(
                    "EXISTS (SELECT 1 FROM elder_profile ep WHERE ep.id = family_relation.elder_id AND ep.deleted = 0 AND (ep.name LIKE {0} OR ep.elder_code LIKE {1}))",
                    likeKw, likeKw)
                    .or().apply(
                            "EXISTS (SELECT 1 FROM sys_user u WHERE u.id = family_relation.family_user_id AND u.deleted = 0 AND (u.real_name LIKE {0} OR u.phone LIKE {1}))",
                            likeKw, likeKw));
        }

        // 待审核记录优先展示，其次按已通过/已驳回及 ID 倒序
        wrapper.last("ORDER BY CASE bind_status WHEN 'PENDING' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, id DESC");

        Page<FamilyRelation> page = familyRelationMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<FamilyRelationVO> records = assembleVOList(page.getRecords());
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), records);
    }

    /**
     * 家属查看自己提交的全部绑定记录（含待审核/已通过/已驳回）
     */
    public List<FamilyRelationVO> listMyBindings(LoginUser loginUser) {
        if (loginUser == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "请先登录");
        }
        List<FamilyRelation> list = familyRelationMapper.selectList(
                new LambdaQueryWrapper<FamilyRelation>()
                        .eq(FamilyRelation::getFamilyUserId, loginUser.getUserId())
                        .orderByDesc(FamilyRelation::getId));
        return assembleVOList(list);
    }

    /**
     * 社区工作人员/管理员审核家属绑定申请
     */
    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void reviewBinding(Long id, FamilyBindReviewRequest request, LoginUser loginUser) {
        FamilyRelation relation = familyRelationMapper.selectById(id);
        if (relation == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "绑定申请记录不存在");
        }

        ElderProfile elder = elderProfileMapper.selectById(relation.getElderId());
        if (elder == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "关联老人档案不存在");
        }
        checkStaffCommunityScope(elder.getCommunityId(), loginUser);

        if (!STATUS_PENDING.equals(relation.getBindStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "当前绑定申请已审核，无法重复操作");
        }

        String remark = request.getReviewRemark() != null ? request.getReviewRemark().trim() : "";
        boolean pass = Boolean.TRUE.equals(request.getPass());
        if (!pass && !StringUtils.hasText(remark)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "驳回时必须填写审核备注");
        }

        String nextStatus = pass ? STATUS_APPROVED : STATUS_REJECTED;
        String finalRemark = pass ? (StringUtils.hasText(remark) ? remark : "社区审核通过") : remark;
        int updated = familyRelationMapper.reviewBindingAtomically(
                id, nextStatus, loginUser.getUserId(), finalRemark);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "当前绑定申请已被审核，无法重复操作");
        }

        if (pass && Integer.valueOf(1).equals(relation.getIsPrimary())) {
            familyRelationMapper.clearOtherPrimaryByElderId(relation.getElderId(), relation.getId());
        }
    }

    /**
     * 解除已通过的家属绑定关系（仅 APPROVED 可解除，家属本人、本社区 DISPATCHER 或绑定社区的 AREA_ADMIN 可操作）
     */
    @Transactional(rollbackFor = Exception.class)
    public void unbind(Long id, LoginUser loginUser) {
        FamilyRelation relation = familyRelationMapper.selectById(id);
        if (relation == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "绑定记录不存在");
        }

        if (hasRole(loginUser, RoleCode.AREA_ADMIN) || hasRole(loginUser, RoleCode.DISPATCHER)) {
            ElderProfile elder = elderProfileMapper.selectById(relation.getElderId());
            if (elder == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "关联老人档案不存在");
            }
            checkStaffCommunityScope(elder.getCommunityId(), loginUser);
        } else if (hasRole(loginUser, RoleCode.FAMILY)) {
            if (!Objects.equals(relation.getFamilyUserId(), loginUser.getUserId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权解除他人的家属绑定关系");
            }
        } else {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权解除家属绑定关系");
        }

        if (!STATUS_APPROVED.equals(relation.getBindStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "仅已通过的绑定关系支持解除");
        }

        familyRelationMapper.deleteById(id);
    }

    /**
     * 公共绑定归属校验方法（供预约、应急上报等需要校验“本人或已绑定老人”的模块统一复用）
     */
    public ElderProfile assertCanOperateElder(Long elderId, LoginUser loginUser) {
        ElderProfile elder = elderProfileMapper.selectById(elderId);
        if (elder == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "老人档案不存在");
        }
        if (hasRole(loginUser, RoleCode.AREA_ADMIN) || hasRole(loginUser, RoleCode.DISPATCHER)) {
            checkStaffCommunityScope(elder.getCommunityId(), loginUser);
            return elder;
        }
        if (hasRole(loginUser, RoleCode.ELDER)) {
            if (!Objects.equals(elder.getUserId(), loginUser.getUserId())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "只能操作本人档案相关业务");
            }
            return elder;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            Long approvedCount = familyRelationMapper.selectCount(
                    new LambdaQueryWrapper<FamilyRelation>()
                            .eq(FamilyRelation::getElderId, elderId)
                            .eq(FamilyRelation::getFamilyUserId, loginUser.getUserId())
                            .eq(FamilyRelation::getBindStatus, STATUS_APPROVED));
            if (approvedCount == null || approvedCount <= 0) {
                throw new BusinessException(ResultCode.FORBIDDEN, "只能操作已审核绑定的老人档案");
            }
            return elder;
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权操作该老人档案");
    }

    private List<FamilyRelationVO> assembleVOList(List<FamilyRelation> relations) {
        if (relations == null || relations.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> elderIds = relations.stream().map(FamilyRelation::getElderId).collect(Collectors.toSet());
        Map<Long, ElderProfile> elderMap = elderProfileMapper.selectBatchIds(elderIds).stream()
                .collect(Collectors.toMap(ElderProfile::getId, Function.identity(), (a, b) -> a));

        Set<Long> userIds = new HashSet<>();
        for (FamilyRelation r : relations) {
            userIds.add(r.getFamilyUserId());
            if (r.getReviewerId() != null) {
                userIds.add(r.getReviewerId());
            }
        }
        Map<Long, SysUser> userMap = userIds.isEmpty()
                ? Collections.emptyMap()
                : sysUserMapper.selectBatchIds(userIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        Map<Long, String> communityMap = communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));

        return relations.stream().map(r -> {
            ElderProfile elder = elderMap.get(r.getElderId());
            SysUser familyUser = userMap.get(r.getFamilyUserId());
            SysUser reviewer = r.getReviewerId() != null ? userMap.get(r.getReviewerId()) : null;
            Long commId = elder != null ? elder.getCommunityId() : null;

            return FamilyRelationVO.builder()
                    .id(r.getId())
                    .elderId(r.getElderId())
                    .elderCode(elder != null ? elder.getElderCode() : "")
                    .elderName(elder != null ? elder.getName() : "未知老人")
                    .elderPhone(elder != null ? elder.getPhone() : null)
                    .elderAddress(elder != null ? elder.getAddress() : "")
                    .communityId(commId)
                    .communityName(commId != null ? communityMap.getOrDefault(commId, "未知社区") : "")
                    .familyUserId(r.getFamilyUserId())
                    .familyName(familyUser != null ? familyUser.getRealName() : "未知家属")
                    .familyPhone(familyUser != null ? familyUser.getPhone() : null)
                    .relationType(r.getRelationType())
                    .isPrimary(r.getIsPrimary())
                    .bindStatus(r.getBindStatus())
                    .reviewerId(r.getReviewerId())
                    .reviewerName(reviewer != null ? reviewer.getRealName() : null)
                    .reviewRemark(r.getReviewRemark())
                    .createTime(r.getCreateTime())
                    .updateTime(r.getUpdateTime())
                    .build();
        }).toList();
    }

    private void checkStaffCommunityScope(Long targetCommunityId, LoginUser loginUser) {
        SecurityScopeUtils.assertCommunityAllowed(loginUser, targetCommunityId);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        return SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }
}
