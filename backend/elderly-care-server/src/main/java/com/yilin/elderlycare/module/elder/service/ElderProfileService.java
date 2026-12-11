package com.yilin.elderlycare.module.elder.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.StaffIdentityGuard;
import com.yilin.elderlycare.common.util.CsvExportUtils;
import com.yilin.elderlycare.module.elder.dto.ElderProfileCreateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileQueryRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileUpdateRequest;
import com.yilin.elderlycare.module.elder.dto.ElderProfileVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.mapper.ElderProfileMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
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

    private static final Set<String> VALID_LIVING_STATUS = Set.of("ALONE", "COUPLE", "WITH_FAMILY");
    private static final Set<String> VALID_CARE_LEVELS = Set.of("SELF_CARE", "MILD", "MODERATE", "SEVERE");
    private static final Pattern RAW_ID_18 = Pattern.compile("^\\d{17}[\\dXx]$");
    private static final Pattern RAW_ID_15 = Pattern.compile("^\\d{15}$");

    private static final int EXPORT_BATCH_SIZE = 200;

    private final ElderProfileMapper elderProfileMapper;
    private final CommunityInfoMapper communityInfoMapper;
    private final StaffIdentityGuard staffIdentityGuard;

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

        CsvExportUtils.prepareCsvResponse(response, "elders");
        OutputStream out = response.getOutputStream();
        CsvExportUtils.writeBom(out);
        BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));

        CsvExportUtils.writeRow(writer, Arrays.asList(
                "档案编号", "姓名", "性别", "出生日期", "联系电话(后四位)", "所属社区",
                "居住情况", "照护等级", "生活关注标签", "紧急联系人", "紧急联系电话(后四位)",
                "档案状态", "创建时间"
        ));

        if (wrapper != null) {
            long pageNum = 1L;
            while (true) {
                Page<ElderProfile> page = elderProfileMapper.selectPage(
                        new Page<>(pageNum, EXPORT_BATCH_SIZE, false), wrapper);
                List<ElderProfile> records = page.getRecords();
                if (records.isEmpty()) {
                    break;
                }
                for (ElderProfile entity : records) {
                    CsvExportUtils.writeRow(writer, Arrays.asList(
                            entity.getElderCode(),
                            entity.getName(),
                            formatGender(entity.getGender()),
                            entity.getBirthDate() != null ? entity.getBirthDate().toString() : "",
                            CsvExportUtils.maskPhoneLast4(entity.getPhone()),
                            communityMap.getOrDefault(entity.getCommunityId(), "-"),
                            translateLivingStatus(entity.getLivingStatus()),
                            translateCareLevel(entity.getCareLevel()),
                            entity.getHealthTags(),
                            entity.getEmergencyContactName(),
                            CsvExportUtils.maskPhoneLast4(entity.getEmergencyContactPhone()),
                            formatElderStatus(entity.getStatus()),
                            CsvExportUtils.formatDateTime(entity.getCreateTime())
                    ));
                }
                writer.flush();
                if (records.size() < EXPORT_BATCH_SIZE) {
                    break;
                }
                pageNum++;
            }
        }
        writer.flush();
    }

    /**
     * 构造复用的老人档案查询条件（返回 null 表示家属未绑定任何已审批老人，直接视为空结果，避免 IN () 语法错误）
     */
    private LambdaQueryWrapper<ElderProfile> buildElderQueryWrapper(ElderProfileQueryRequest query, LoginUser loginUser) {
        LambdaQueryWrapper<ElderProfile> wrapper = new LambdaQueryWrapper<>();
        if (isAdmin(loginUser)) {
            if (query.getCommunityId() != null) {
                wrapper.eq(ElderProfile::getCommunityId, query.getCommunityId());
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
        return toVO(entity, loadCommunityNameMap());
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createElder(ElderProfileCreateRequest request, LoginUser loginUser) {
        staffIdentityGuard.assertSchedulerOnly(loginUser);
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
        staffIdentityGuard.assertSchedulerOnly(loginUser);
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

    private boolean isDispatcher(LoginUser loginUser) {
        return hasRole(loginUser, RoleCode.DISPATCHER);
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
