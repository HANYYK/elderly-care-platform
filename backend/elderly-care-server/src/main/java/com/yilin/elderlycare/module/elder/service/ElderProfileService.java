package com.yilin.elderlycare.module.elder.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.elder.dto.ElderProfileCreateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileQueryRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileUpdateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 老人档案业务服务（含社区数据范围隔离与隐私脱敏校验）
 */
@Service
@RequiredArgsConstructor
public class ElderProfileService {

    private static final Set<String> VALID_LIVING_STATUS = Set.of("ALONE", "COUPLE", "WITH_FAMILY");
    private static final Set<String> VALID_CARE_LEVELS = Set.of("SELF_CARE", "MILD", "MODERATE", "SEVERE");
    private static final Pattern RAW_ID_18 = Pattern.compile("^\\d{17}[\\dXx]$");
    private static final Pattern RAW_ID_15 = Pattern.compile("^\\d{15}$");

    private final ElderProfileMapper elderProfileMapper;
    private final CommunityInfoMapper communityInfoMapper;

    public PageResult<ElderProfileVO> pageElders(ElderProfileQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ElderProfile> wrapper = new LambdaQueryWrapper<>();
        if (isAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                wrapper.eq(ElderProfile::getCommunityId, query.getCommunityId());
            }
        } else if (isStaff(loginUser)) {
            // STAFF 强制锁定本社区数据范围，不信任前端传入的 communityId
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            wrapper.eq(ElderProfile::getCommunityId, staffCommunityId);
        } else if (hasRole(loginUser, RoleCode.ELDER)) {
            wrapper.eq(ElderProfile::getUserId, loginUser.getUserId());
        } else if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> elderIds = elderProfileMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (elderIds.isEmpty()) {
                return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
            }
            wrapper.in(ElderProfile::getId, elderIds);
        } else {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权访问老人档案数据");
        }

        if (StringUtils.hasText(query.getKeyword())) {
            String kw = query.getKeyword().trim();
            wrapper.and(w -> w.like(ElderProfile::getName, kw)
                    .or().like(ElderProfile::getPhone, kw)
                    .or().like(ElderProfile::getElderCode, kw));
        }
        if (StringUtils.hasText(query.getCareLevel())) {
            wrapper.eq(ElderProfile::getCareLevel, query.getCareLevel().trim());
        }
        if (StringUtils.hasText(query.getLivingStatus())) {
            wrapper.eq(ElderProfile::getLivingStatus, query.getLivingStatus().trim());
        }
        if (query.getStatus() != null) {
            wrapper.eq(ElderProfile::getStatus, query.getStatus());
        }
        wrapper.orderByDesc(ElderProfile::getId);

        Page<ElderProfile> page = elderProfileMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<ElderProfile> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        Map<Long, String> communityMap = loadCommunityNameMap();
        List<ElderProfileVO> voList = records.stream()
                .map(entity -> toVO(entity, communityMap))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    public ElderProfileVO getElderDetail(Long id, LoginUser loginUser) {
        ElderProfile entity = findAndCheckCommunityAccess(id, loginUser);
        return toVO(entity, loadCommunityNameMap());
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createElder(ElderProfileCreateRequest request, LoginUser loginUser) {
        Long targetCommunityId = resolveCreateCommunityId(request.getCommunityId(), loginUser);
        validateEnumAndIdCard(request.getLivingStatus(), request.getCareLevel(), request.getIdCardMasked());

        String elderCode;
        if (StringUtils.hasText(request.getElderCode())) {
            elderCode = request.getElderCode().trim();
            if (elderProfileMapper.countAllByElderCode(elderCode) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "档案编号已存在");
            }
        } else {
            elderCode = generateElderCode(targetCommunityId);
        }

        ElderProfile entity = new ElderProfile();
        entity.setUserId(request.getUserId());
        entity.setCommunityId(targetCommunityId);
        entity.setElderCode(elderCode);
        entity.setName(request.getName().trim());
        entity.setGender(request.getGender());
        entity.setBirthDate(request.getBirthDate());
        entity.setIdCardMasked(trimOrNull(request.getIdCardMasked()));
        entity.setPhone(trimOrNull(request.getPhone()));
        entity.setAddress(request.getAddress().trim());
        entity.setLivingStatus(request.getLivingStatus().trim());
        entity.setCareLevel(request.getCareLevel().trim());
        entity.setHealthTags(trimOrNull(request.getHealthTags()));
        entity.setEmergencyContactName(trimOrNull(request.getEmergencyContactName()));
        entity.setEmergencyContactPhone(trimOrNull(request.getEmergencyContactPhone()));
        entity.setStatus(request.getStatus() != null ? request.getStatus() : 1);

        try {
            elderProfileMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }
        return entity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateElder(Long id, ElderProfileUpdateRequest request, LoginUser loginUser) {
        ElderProfile existing = findAndCheckCommunityAccess(id, loginUser);
        validateEnumAndIdCard(request.getLivingStatus(), request.getCareLevel(), request.getIdCardMasked());

        Long nextCommunityId = existing.getCommunityId();
        if (request.getCommunityId() != null && !Objects.equals(request.getCommunityId(), existing.getCommunityId())) {
            if (!isAdmin(loginUser)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
            }
            validateCommunityExists(request.getCommunityId());
            nextCommunityId = request.getCommunityId();
        }

        existing.setUserId(request.getUserId());
        existing.setCommunityId(nextCommunityId);
        existing.setName(request.getName().trim());
        existing.setGender(request.getGender());
        existing.setBirthDate(request.getBirthDate());
        existing.setIdCardMasked(trimOrNull(request.getIdCardMasked()));
        existing.setPhone(trimOrNull(request.getPhone()));
        existing.setAddress(request.getAddress().trim());
        existing.setLivingStatus(request.getLivingStatus().trim());
        existing.setCareLevel(request.getCareLevel().trim());
        existing.setHealthTags(trimOrNull(request.getHealthTags()));
        existing.setEmergencyContactName(trimOrNull(request.getEmergencyContactName()));
        existing.setEmergencyContactPhone(trimOrNull(request.getEmergencyContactPhone()));
        if (request.getStatus() != null) {
            existing.setStatus(request.getStatus());
        }

        try {
            elderProfileMapper.updateById(existing);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteElder(Long id, LoginUser loginUser) {
        findAndCheckCommunityAccess(id, loginUser);
        long activeOrders = elderProfileMapper.countActiveOrdersByElderId(id);
        if (activeOrders > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该老人存在进行中的服务订单，无法删除档案");
        }
        elderProfileMapper.deleteById(id);
    }

    private ElderProfile findAndCheckCommunityAccess(Long id, LoginUser loginUser) {
        ElderProfile entity = elderProfileMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "老人档案不存在");
        }
        if (isAdmin(loginUser)) {
            return entity;
        }
        if (isStaff(loginUser)) {
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            if (!Objects.equals(entity.getCommunityId(), staffCommunityId)) {
                // 明确返回 403 阻止跨社区探测，不用 404 遮掩
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
            }
            return entity;
        }
        if (hasRole(loginUser, RoleCode.ELDER) && Objects.equals(entity.getUserId(), loginUser.getUserId())) {
            return entity;
        }
        if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> elderIds = elderProfileMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (elderIds.contains(entity.getId())) {
                return entity;
            }
        }
        throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区或未关联老人档案");
    }

    private Long resolveCreateCommunityId(Long requestedCommunityId, LoginUser loginUser) {
        if (isAdmin(loginUser)) {
            if (requestedCommunityId == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "所属社区不能为空");
            }
            validateCommunityExists(requestedCommunityId);
            return requestedCommunityId;
        }
        Long staffCommunityId = requireStaffCommunityId(loginUser);
        if (requestedCommunityId != null && !Objects.equals(requestedCommunityId, staffCommunityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
        }
        return staffCommunityId;
    }

    private void validateCommunityExists(Long communityId) {
        if (communityInfoMapper.selectById(communityId) == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "所选社区不存在");
        }
    }

    private void validateEnumAndIdCard(String livingStatus, String careLevel, String idCardMasked) {
        if (!VALID_LIVING_STATUS.contains(livingStatus.trim())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "居住情况取值非法");
        }
        if (!VALID_CARE_LEVELS.contains(careLevel.trim())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "照护等级取值非法");
        }
        if (StringUtils.hasText(idCardMasked)) {
            String val = idCardMasked.trim();
            if (RAW_ID_18.matcher(val).matches() || RAW_ID_15.matcher(val).matches() || !val.contains("*")) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "请仅提交脱敏证件号");
            }
        }
    }

    private String generateElderCode(Long communityId) {
        String prefix = String.format("SQ%03d", communityId);
        String maxCode = elderProfileMapper.selectMaxSeqCodeByPrefix(prefix);
        int nextSeq = 1;
        if (StringUtils.hasText(maxCode) && maxCode.length() > prefix.length()) {
            try {
                nextSeq = Integer.parseInt(maxCode.substring(prefix.length())) + 1;
            } catch (NumberFormatException ignored) {
                nextSeq = 1;
            }
        }
        return prefix + String.format("%04d", nextSeq);
    }

    private BusinessException translateDuplicateException(DuplicateKeyException ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("uk_elder_user_id")) {
            return new BusinessException(ResultCode.CONFLICT, "该登录账号已关联其他老人档案");
        }
        return new BusinessException(ResultCode.CONFLICT, "档案编号已存在");
    }

    private boolean isAdmin(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.ADMIN);
    }

    private boolean isStaff(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.STAFF);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return loginUser != null && loginUser.getRoles() != null && loginUser.getRoles().contains(roleCode);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        if (loginUser == null || loginUser.getCommunityId() == null) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前工作人员未绑定所属社区");
        }
        return loginUser.getCommunityId();
    }

    private Map<Long, String> loadCommunityNameMap() {
        return communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
    }

    private String trimOrNull(String val) {
        return StringUtils.hasText(val) ? val.trim() : null;
    }

    private ElderProfileVO toVO(ElderProfile entity, Map<Long, String> communityMap) {
        ElderProfileVO vo = new ElderProfileVO();
        vo.setId(entity.getId());
        vo.setUserId(entity.getUserId());
        vo.setCommunityId(entity.getCommunityId());
        vo.setCommunityName(communityMap.getOrDefault(entity.getCommunityId(), "-"));
        vo.setElderCode(entity.getElderCode());
        vo.setName(entity.getName());
        vo.setGender(entity.getGender());
        vo.setBirthDate(entity.getBirthDate());
        vo.setIdCardMasked(entity.getIdCardMasked());
        vo.setPhone(entity.getPhone());
        vo.setAddress(entity.getAddress());
        vo.setLivingStatus(entity.getLivingStatus());
        vo.setCareLevel(entity.getCareLevel());
        vo.setHealthTags(entity.getHealthTags());
        vo.setEmergencyContactName(entity.getEmergencyContactName());
        vo.setEmergencyContactPhone(entity.getEmergencyContactPhone());
        vo.setStatus(entity.getStatus());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
