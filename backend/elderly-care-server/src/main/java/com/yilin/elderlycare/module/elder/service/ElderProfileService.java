package com.yilin.elderlycare.module.elder.service;

import com.yilin.elderlycare.module.system.service.PrivacyService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.common.util.CsvExportUtils;
import com.yilin.elderlycare.module.elder.dto.ElderProfileCreateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileQueryRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileUpdateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Arrays;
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
    private final PrivacyService privacy;


    private static final Set<String> VALID_LIVING_STATUS = Set.of("ALONE", "COUPLE", "WITH_FAMILY");
    private static final Set<String> VALID_CARE_LEVELS = Set.of("SELF_CARE", "MILD", "MODERATE", "SEVERE");
    private static final Pattern RAW_ID_18 = Pattern.compile("^\\d{17}[\\dXx]$");
    private static final Pattern RAW_ID_15 = Pattern.compile("^\\d{15}$");

    private static final int EXPORT_BATCH_SIZE = 200;
    private static final long MAX_EXPORT_ROWS = 5_000L;
    private static final int MAX_CODE_RETRIES = 3;

    private final ElderProfileMapper elderProfileMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final SysUserMapper sysUserMapper;

    public PageResult<ElderProfileVO> pageElders(ElderProfileQueryRequest query, LoginUser loginUser) {
        long safePageNum = Math.max(1L, query.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, query.getPageSize()));

        LambdaQueryWrapper<ElderProfile> wrapper = buildElderQueryWrapper(query, loginUser);
        if (wrapper == null) {
            return new PageResult<>(0, safePageNum, safePageSize, Collections.emptyList());
        }

        Page<ElderProfile> page = elderProfileMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<ElderProfile> records = page.getRecords();
        if (records.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        Map<Long, String> communityMap = loadCommunityNameMap();
        List<ElderProfileVO> voList = records.stream()
                .map(entity -> toVO(entity, communityMap))
                .toList();
        if (isAreaAdmin(loginUser) || isDispatcher(loginUser)) {
            for(var vo:voList) {
                vo.setName(PrivacyService.name(vo.getName()));
                vo.setPhone(PrivacyService.phone(vo.getPhone()));
                vo.setAddress(vo.getCommunityName());
                vo.setHealthTags(null);
                vo.setEmergencyContactName(PrivacyService.name(vo.getEmergencyContactName()));
                vo.setEmergencyContactPhone(PrivacyService.phone(vo.getEmergencyContactPhone()));
            }
        }
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), voList);
    }

    /**
     * 流式导出老人档案 CSV（先校验权限与数据范围，再按 200 条分页流式写入响应流）
     */
    public void exportElders(ElderProfileQueryRequest query,
                             LoginUser loginUser,
                             HttpServletResponse response) throws IOException {
        // 先构造并校验查询范围，异常时由全局异常处理器返回标准 JSON
        LambdaQueryWrapper<ElderProfile> wrapper = buildElderQueryWrapper(query, loginUser);
        Map<Long, String> communityMap = loadCommunityNameMap();

        privacy.export(loginUser,query.getCommunityId(),"EXPORT_ELDER",wrapper==null?0:elderProfileMapper.selectCount(wrapper));
        CsvExportUtils.prepareCsvResponse(response, "elders");
        response.setHeader("Cache-Control","private, no-store");
        OutputStream out = response.getOutputStream();
        CsvExportUtils.writeBom(out);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));

        CsvExportUtils.writeRow(writer, Arrays.asList(
                "档案编号", "姓名", "性别", "出生日期", "联系电话(后四位)", "所属社区",
                "居住情况", "照护等级",
                "档案状态", "创建时间"
        ));

        if (wrapper != null) {
            Long lastId = null;
            long exportedCount = 0L;
            while (exportedCount < MAX_EXPORT_ROWS) {
                LambdaQueryWrapper<ElderProfile> batchWrapper = buildElderQueryWrapper(query, loginUser);
                if (batchWrapper == null) {
                    break;
                }
                if (lastId != null) {
                    batchWrapper.lt(ElderProfile::getId, lastId);
                }
                batchWrapper.last("LIMIT " + EXPORT_BATCH_SIZE);
                List<ElderProfile> records = elderProfileMapper.selectList(batchWrapper);
                if (records.isEmpty()) {
                    break;
                }
                for (ElderProfile entity : records) {
                    if (exportedCount >= MAX_EXPORT_ROWS) {
                        break;
                    }
                    CsvExportUtils.writeRow(writer, Arrays.asList(
                            entity.getElderCode(),
                            PrivacyService.name(entity.getName()),
                            formatGender(entity.getGender()),
                            entity.getBirthDate() != null ? entity.getBirthDate().toString() : "",
                            CsvExportUtils.maskPhoneLast4(entity.getPhone()),
                            communityMap.getOrDefault(entity.getCommunityId(), "-"),
                            translateLivingStatus(entity.getLivingStatus()),
                            translateCareLevel(entity.getCareLevel()),
                            formatElderStatus(entity.getStatus()),
                            CsvExportUtils.formatDateTime(entity.getCreateTime())
                    ));
                    exportedCount++;
                }
                writer.flush();
                if (records.size() < EXPORT_BATCH_SIZE) {
                    break;
                }
                lastId = records.get(records.size() - 1).getId();
            }
        }
        writer.flush();
    }

    /**
     * 构造复用的老人档案查询条件（返回 null 表示家属未绑定任何已审批老人，直接视为空结果，避免 IN () 语法错误）
     */
    private LambdaQueryWrapper<ElderProfile> buildElderQueryWrapper(ElderProfileQueryRequest query, LoginUser loginUser) {
        LambdaQueryWrapper<ElderProfile> wrapper = new LambdaQueryWrapper<>();
        if (isAreaAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                SecurityScopeUtils.assertCommunityAllowed(loginUser, query.getCommunityId());
                wrapper.eq(ElderProfile::getCommunityId, query.getCommunityId());
            } else {
                SecurityScopeUtils.applyCommunityScope(wrapper, loginUser, ElderProfile::getCommunityId);
            }
        } else if (isDispatcher(loginUser)) {
            // DISPATCHER 强制锁定本社区数据范围，不信任前端传入的 communityId
            Long staffCommunityId = requireStaffCommunityId(loginUser);
            wrapper.eq(ElderProfile::getCommunityId, staffCommunityId);
        } else if (hasRole(loginUser, RoleCode.ELDER)) {
            wrapper.eq(ElderProfile::getUserId, loginUser.getUserId());
        } else if (hasRole(loginUser, RoleCode.FAMILY)) {
            List<Long> elderIds = elderProfileMapper.selectApprovedElderIdsByFamilyUserId(loginUser.getUserId());
            if (elderIds.isEmpty()) {
                return null;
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
        return wrapper;
    }

    public ElderProfileVO getElderDetail(Long id, LoginUser loginUser) {
        ElderProfile entity = findAndCheckCommunityAccess(id, loginUser);
        if (isAreaAdmin(loginUser) || isDispatcher(loginUser)) {
            if(!loginUser.getPermissions().contains("privacy:sensitive:view"))
                throw new BusinessException(ResultCode.FORBIDDEN,"无权查看敏感信息");
            privacy.access(loginUser,entity.getCommunityId(),"VIEW_ELDER",id);
        }
        var detail=toVO(entity, loadCommunityNameMap());
        return detail;
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public Long createElder(ElderProfileCreateRequest request, LoginUser loginUser) {
        Long targetCommunityId = resolveCreateCommunityId(request.getCommunityId(), loginUser);
        validateUserBinding(request.getUserId(), targetCommunityId);
        validateEnumAndIdCard(request.getLivingStatus(), request.getCareLevel(), request.getIdCardMasked());

        boolean manualCode = StringUtils.hasText(request.getElderCode());
        String elderCode = null;
        if (manualCode) {
            elderCode = request.getElderCode().trim();
            if (elderProfileMapper.countAllByElderCode(elderCode) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "档案编号已存在");
            }
        }

        ElderProfile entity = new ElderProfile();
        entity.setUserId(request.getUserId());
        entity.setCommunityId(targetCommunityId);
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

        String elderPrefix = String.format("SQ%03d", targetCommunityId);
        int baseSeq = manualCode ? 0 : resolveNextElderSeq(elderPrefix);
        int maxTries = manualCode ? 1 : MAX_CODE_RETRIES;
        for (int attempt = 1; attempt <= maxTries; attempt++) {
            // 同事务 REPEATABLE READ 下重试不能依赖重查旧快照，直接递增值避开并发冲突
            entity.setElderCode(manualCode ? elderCode : elderPrefix + String.format("%04d", baseSeq + attempt - 1));
            try {
                elderProfileMapper.insert(entity);
                return entity.getId();
            } catch (DuplicateKeyException ex) {
                String msg = ex.getMessage();
                if ((msg != null && msg.contains("uk_elder_user_id")) || attempt == maxTries) {
                    throw translateDuplicateException(ex);
                }
            }
        }
        throw new BusinessException(ResultCode.CONFLICT, "老人档案创建失败，请重试");
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void updateElder(Long id, ElderProfileUpdateRequest request, LoginUser loginUser) {
        ElderProfile existing = findAndCheckCommunityAccess(id, loginUser);
        validateEnumAndIdCard(request.getLivingStatus(), request.getCareLevel(), request.getIdCardMasked());

        Long nextCommunityId = existing.getCommunityId();
        boolean communityChanged = false;
        if (request.getCommunityId() != null && !Objects.equals(request.getCommunityId(), existing.getCommunityId())) {
            if (!isAreaAdmin(loginUser)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
            }
            validateCommunityExists(request.getCommunityId());
            SecurityScopeUtils.assertCommunityAllowed(loginUser, request.getCommunityId());
            if (elderProfileMapper.countActiveOrdersByElderId(id) > 0) {
                throw new BusinessException(ResultCode.CONFLICT, "该老人存在进行中的服务订单，暂不允许跨社区迁移");
            }
            nextCommunityId = request.getCommunityId();
            communityChanged = true;
        }

        // 显式清空时解绑；未传 userId 且未声明清空时保留原绑定，避免误解绑
        Long targetUserId;
        if (request.getUserId() != null) {
            targetUserId = request.getUserId();
        } else if (Boolean.TRUE.equals(request.getClearUserId())) {
            targetUserId = null;
        } else {
            targetUserId = existing.getUserId();
        }
        boolean userChanged = !Objects.equals(targetUserId, existing.getUserId());
        if (targetUserId != null) {
            if (communityChanged && !userChanged) {
                validateElderUserRole(targetUserId);
            } else {
                validateUserBinding(targetUserId, nextCommunityId);
            }
        }

        LambdaUpdateWrapper<ElderProfile> updateWrapper = new LambdaUpdateWrapper<ElderProfile>()
                .eq(ElderProfile::getId, id)
                .set(ElderProfile::getUserId, targetUserId)
                .set(ElderProfile::getCommunityId, nextCommunityId)
                .set(ElderProfile::getName, request.getName().trim())
                .set(ElderProfile::getGender, request.getGender())
                .set(ElderProfile::getBirthDate, request.getBirthDate())
                .set(ElderProfile::getIdCardMasked, trimOrNull(request.getIdCardMasked()))
                .set(ElderProfile::getPhone, trimOrNull(request.getPhone()))
                .set(ElderProfile::getAddress, request.getAddress().trim())
                .set(ElderProfile::getLivingStatus, request.getLivingStatus().trim())
                .set(ElderProfile::getCareLevel, request.getCareLevel().trim())
                .set(ElderProfile::getHealthTags, trimOrNull(request.getHealthTags()))
                .set(ElderProfile::getEmergencyContactName, trimOrNull(request.getEmergencyContactName()))
                .set(ElderProfile::getEmergencyContactPhone, trimOrNull(request.getEmergencyContactPhone()))
                .set(request.getStatus() != null, ElderProfile::getStatus, request.getStatus())
                .set(ElderProfile::getUpdateTime, LocalDateTime.now());

        try {
            elderProfileMapper.update(null, updateWrapper);
        } catch (DuplicateKeyException ex) {
            throw translateDuplicateException(ex);
        }

        if (communityChanged && targetUserId != null) {
            SysUser boundUser = sysUserMapper.selectById(targetUserId);
            if (boundUser != null) {
                int nextVersion = (boundUser.getTokenVersion() != null ? boundUser.getTokenVersion() : 0) + 1;
                sysUserMapper.update(null, new LambdaUpdateWrapper<SysUser>()
                        .eq(SysUser::getId, targetUserId)
                        .set(SysUser::getCommunityId, nextCommunityId)
                        .set(SysUser::getTokenVersion, nextVersion)
                        .set(SysUser::getUpdateTime, LocalDateTime.now()));
            }
        }
    }

    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public void deleteElder(Long id, LoginUser loginUser) {
        findAndCheckCommunityAccess(id, loginUser);
        long activeOrders = elderProfileMapper.countActiveOrdersByElderId(id);
        if (activeOrders > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该老人存在进行中的服务订单，无法删除档案");
        }
        elderProfileMapper.clearUserIdBeforeDelete(id);
        elderProfileMapper.deleteById(id);
    }

    private ElderProfile findAndCheckCommunityAccess(Long id, LoginUser loginUser) {
        ElderProfile entity = elderProfileMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "老人档案不存在");
        }
        if (isAreaAdmin(loginUser)) {
            SecurityScopeUtils.assertCommunityAllowed(loginUser, entity.getCommunityId());
            return entity;
        }
        if (isDispatcher(loginUser)) {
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
        if (isAreaAdmin(loginUser)) {
            if (requestedCommunityId == null) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "所属社区不能为空");
            }
            validateCommunityExists(requestedCommunityId);
            SecurityScopeUtils.assertCommunityAllowed(loginUser, requestedCommunityId);
            return requestedCommunityId;
        }
        Long staffCommunityId = requireStaffCommunityId(loginUser);
        if (requestedCommunityId != null && !Objects.equals(requestedCommunityId, staffCommunityId)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权操作其他社区数据");
        }
        return staffCommunityId;
    }

    private void validateUserBinding(Long userId, Long targetCommunityId) {
        if (userId == null) {
            return;
        }
        SysUser user = validateElderUserRole(userId);
        if (!Objects.equals(user.getCommunityId(), targetCommunityId)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关联登录账号所属社区与老人档案不一致");
        }
    }

    private SysUser validateElderUserRole(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "关联登录账号不存在");
        }
        List<String> roles = sysUserMapper.selectRoleCodesByUserId(userId);
        if (!roles.contains(RoleCode.ELDER)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "老人档案仅允许关联 ELDER 角色账号");
        }
        return user;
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

    private int resolveNextElderSeq(String prefix) {
        List<String> existingCodes = elderProfileMapper.selectCodesByPrefix(prefix);
        int maxSeq = 0;
        for (String code : existingCodes) {
            if (code != null && code.length() > prefix.length()) {
                try {
                    int seq = Integer.parseInt(code.substring(prefix.length()));
                    if (seq > maxSeq) {
                        maxSeq = seq;
                    }
                } catch (NumberFormatException ignored) {
                    // 忽略含非数字后缀的手工编号，防止字典序最大值破坏自动流水生成
                }
            }
        }
        return maxSeq + 1;
    }

    private BusinessException translateDuplicateException(DuplicateKeyException ex) {
        String msg = ex.getMessage();
        if (msg != null && msg.contains("uk_elder_user_id")) {
            return new BusinessException(ResultCode.CONFLICT, "该登录账号已关联其他老人档案");
        }
        return new BusinessException(ResultCode.CONFLICT, "档案编号已存在");
    }

    private boolean isAreaAdmin(LoginUser loginUser) {
        return SecurityScopeUtils.isAreaAdmin(loginUser);
    }

    private boolean isDispatcher(LoginUser loginUser) {
        return SecurityScopeUtils.isDispatcher(loginUser);
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }

    private Long requireStaffCommunityId(LoginUser loginUser) {
        return SecurityScopeUtils.requireDispatcherCommunityId(loginUser);
    }

    private Map<Long, String> loadCommunityNameMap() {
        return communityInfoMapper.selectList(null).stream()
                .collect(Collectors.toMap(CommunityInfo::getId, CommunityInfo::getCommunityName, (a, b) -> a));
    }

    private String trimOrNull(String val) {
        return StringUtils.hasText(val) ? val.trim() : null;
    }

    private String formatGender(Integer gender) {
        if (Integer.valueOf(1).equals(gender)) {
            return "男";
        }
        if (Integer.valueOf(2).equals(gender)) {
            return "女";
        }
        return "";
    }

    private String translateLivingStatus(String livingStatus) {
        if (livingStatus == null) {
            return "";
        }
        return switch (livingStatus) {
            case "ALONE" -> "独居";
            case "COUPLE" -> "老两口";
            case "WITH_FAMILY" -> "与子女同住";
            default -> livingStatus;
        };
    }

    private String translateCareLevel(String careLevel) {
        if (careLevel == null) {
            return "";
        }
        return switch (careLevel) {
            case "SELF_CARE" -> "自理";
            case "MILD" -> "轻度照护";
            case "MODERATE" -> "中度照护";
            case "SEVERE" -> "重度照护";
            default -> careLevel;
        };
    }

    private String formatElderStatus(Integer status) {
        if (Integer.valueOf(1).equals(status)) {
            return "在管";
        }
        if (Integer.valueOf(0).equals(status)) {
            return "停用";
        }
        return "";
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
