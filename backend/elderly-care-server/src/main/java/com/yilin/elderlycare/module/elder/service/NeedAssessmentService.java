package com.yilin.elderlycare.module.elder.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SchedulerOnly;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.elder.dto.AssessmentSubmitRequest;
import com.yilin.elderlycare.module.elder.dto.AssessmentVO;
import com.yilin.elderlycare.module.elder.entity.ElderProfile;
import com.yilin.elderlycare.module.elder.entity.NeedAssessment;
import com.yilin.elderlycare.module.elder.mapper.NeedAssessmentMapper;
import com.yilin.elderlycare.module.system.entity.CommunityInfo;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.CommunityInfoMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 社区养老需求辅助评估业务服务（非医学诊断，仅用于社区养老服务分级与项目参考）
 */
@Service
@RequiredArgsConstructor
public class NeedAssessmentService {

    /** 固定非医学诊断免责声明，所有评估响应必须携带 */
    public static final String NON_MEDICAL_DISCLAIMER = "本结果仅用于社区养老服务安排参考，不构成医学诊断或医疗建议";

    public static final String LEVEL_1_LIGHT = "LEVEL_1_LIGHT";
    public static final String LEVEL_2_MEDIUM = "LEVEL_2_MEDIUM";
    public static final String LEVEL_3_INTENSIVE = "LEVEL_3_INTENSIVE";

    private static final int ADL_MIN = 0;
    private static final int ADL_MAX = 100;
    private static final int RISK_MIN = 0;
    private static final int RISK_MAX = 50;
    private static final int SOCIAL_MIN = 0;
    private static final int SOCIAL_MAX = 50;

    private static final int INTENSIVE_ADL_THRESHOLD = 40;
    private static final BigDecimal MEDIUM_COMPOSITE_THRESHOLD = new BigDecimal("45.00");
    private static final BigDecimal WEIGHT_ADL = new BigDecimal("0.5");
    private static final BigDecimal WEIGHT_LIVING_RISK = new BigDecimal("0.3");
    private static final BigDecimal WEIGHT_SOCIAL_SUPPORT = new BigDecimal("0.2");

    private final NeedAssessmentMapper needAssessmentMapper;
    private final FamilyRelationService familyRelationService;
    private final SysUserMapper sysUserMapper;
    private final CommunityInfoMapper communityInfoMapper;

    /**
     * 评估规则计算结果载体
     */
    public record EvaluationResult(
            BigDecimal compositeScore,
            String suggestedLevel,
            List<String> recommendedServiceList,
            String recommendedServicesCsv
    ) {
    }

    /**
     * 社区养老需求辅助评估核心分级与服务推荐规则（独立规则方法，仅作社区服务安排参考，非医学诊断）。
     *
     * <p>规则出处：依据《社区居家养老服务分级参考规范》简化加权模型及平台任务14需求约定：
     * <ol>
     *   <li>输入区间校验：日常活动辅助自理分 adlScore ∈ [0, 100]，居家环境照护需求分 livingRiskScore ∈ [0, 50]，
     *       陪伴与社交支持需求分 socialSupportScore ∈ [0, 50]，任意一项越界直接抛出 BAD_REQUEST。</li>
     *   <li>综合需求分计算：compositeScore = (100 - adlScore) * 0.5 + livingRiskScore * 0.3 + socialSupportScore * 0.2，
     *       采用四舍五入保留两位小数（HALF_UP）。</li>
     *   <li>服务分级判定（优先级顺序）：
     *       <ul>
     *         <li>若 adlScore &lt; 40 → LEVEL_3_INTENSIVE（重点照护优先触发，不再看综合需求分）；</li>
     *         <li>否则若 compositeScore &gt;= 45.00 → LEVEL_2_MEDIUM（中度服务需求）；</li>
     *         <li>否则 → LEVEL_1_LIGHT（轻度基础服务需求）。</li>
     *       </ul>
     *   </li>
     *   <li>基础建议服务分类映射（限定于平台 6 类社区服务 MEAL/CLEANING/BATH/ESCORT/REHAB/COMPANION）：
     *       <ul>
     *         <li>LEVEL_3_INTENSIVE：BATH, ESCORT, REHAB, MEAL</li>
     *         <li>LEVEL_2_MEDIUM：CLEANING, MEAL, REHAB</li>
     *         <li>LEVEL_1_LIGHT：MEAL, COMPANION</li>
     *       </ul>
     *   </li>
     *   <li>按老人居住情况 elder_profile.living_status 做生活场景补齐（去重保序）：
     *       <ul>
     *         <li>ALONE（独居）：追加 COMPANION（强化日常上门探访与关怀陪伴）；</li>
     *         <li>COUPLE（老两口）：追加 ESCORT（高龄老两口互助但外出办事/就医常缺子女陪同，补充陪诊协助）；</li>
     *         <li>WITH_FAMILY（与子女同住）：不额外追加。</li>
     *       </ul>
     *   </li>
     * </ol>
     */
    public static EvaluationResult evaluateNeed(Integer adlScore,
                                                Integer livingRiskScore,
                                                Integer socialSupportScore,
                                                String livingStatus) {
        if (adlScore == null || adlScore < ADL_MIN || adlScore > ADL_MAX) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "日常活动辅助自理分必须在 0 至 100 之间");
        }
        if (livingRiskScore == null || livingRiskScore < RISK_MIN || livingRiskScore > RISK_MAX) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "居家环境照护需求分必须在 0 至 50 之间");
        }
        if (socialSupportScore == null || socialSupportScore < SOCIAL_MIN || socialSupportScore > SOCIAL_MAX) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "陪伴与社交支持需求分必须在 0 至 50 之间");
        }

        BigDecimal compositeScore = calculateCompositeScore(adlScore, livingRiskScore, socialSupportScore);

        String suggestedLevel;
        if (adlScore < INTENSIVE_ADL_THRESHOLD) {
            suggestedLevel = LEVEL_3_INTENSIVE;
        } else if (compositeScore.compareTo(MEDIUM_COMPOSITE_THRESHOLD) >= 0) {
            suggestedLevel = LEVEL_2_MEDIUM;
        } else {
            suggestedLevel = LEVEL_1_LIGHT;
        }

        LinkedHashSet<String> serviceSet = new LinkedHashSet<>();
        switch (suggestedLevel) {
            case LEVEL_3_INTENSIVE -> serviceSet.addAll(List.of("BATH", "ESCORT", "REHAB", "MEAL"));
            case LEVEL_2_MEDIUM -> serviceSet.addAll(List.of("CLEANING", "MEAL", "REHAB"));
            default -> serviceSet.addAll(List.of("MEAL", "COMPANION"));
        }

        if ("ALONE".equals(livingStatus)) {
            serviceSet.add("COMPANION");
        } else if ("COUPLE".equals(livingStatus)) {
            serviceSet.add("ESCORT");
        }
        // WITH_FAMILY（与子女同住）按规则不额外追加

        List<String> recommendedList = List.copyOf(serviceSet);
        String recommendedCsv = String.join(",", recommendedList);
        return new EvaluationResult(compositeScore, suggestedLevel, recommendedList, recommendedCsv);
    }

    /**
     * 按统一加权公式计算综合需求分（保留两位小数）
     */
    public static BigDecimal calculateCompositeScore(int adlScore, int livingRiskScore, int socialSupportScore) {
        BigDecimal adlPart = BigDecimal.valueOf(ADL_MAX - adlScore).multiply(WEIGHT_ADL);
        BigDecimal riskPart = BigDecimal.valueOf(livingRiskScore).multiply(WEIGHT_LIVING_RISK);
        BigDecimal socialPart = BigDecimal.valueOf(socialSupportScore).multiply(WEIGHT_SOCIAL_SUPPORT);
        return adlPart.add(riskPart).add(socialPart).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 提交社区养老需求辅助评估（仅管理员及本社区工作人员可执行）
     */
    @SchedulerOnly
    @Transactional(rollbackFor = Exception.class)
    public AssessmentVO submitAssessment(Long elderId, AssessmentSubmitRequest request, LoginUser loginUser) {
        if (!hasRole(loginUser, RoleCode.AREA_ADMIN) && !hasRole(loginUser, RoleCode.DISPATCHER)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅区域管理员或社区调度员可执行需求辅助评估");
        }

        // 校验老人存在且在当前操作人的社区数据权限范围内
        ElderProfile elder = familyRelationService.assertCanOperateElder(elderId, loginUser);

        EvaluationResult eval = evaluateNeed(
                request.getAdlScore(),
                request.getLivingRiskScore(),
                request.getSocialSupportScore(),
                elder.getLivingStatus());

        String note = StringUtils.hasText(request.getAssessmentNote())
                ? request.getAssessmentNote().trim()
                : null;

        NeedAssessment entity = new NeedAssessment();
        entity.setElderId(elder.getId());
        entity.setAssessorUserId(loginUser.getUserId());
        entity.setAdlScore(request.getAdlScore());
        entity.setLivingRiskScore(request.getLivingRiskScore());
        entity.setSocialSupportScore(request.getSocialSupportScore());
        entity.setSuggestedLevel(eval.suggestedLevel());
        entity.setRecommendedServices(eval.recommendedServicesCsv());
        entity.setAssessmentNote(note);
        entity.setAssessedAt(LocalDateTime.now());

        needAssessmentMapper.insert(entity);

        NeedAssessment saved = needAssessmentMapper.selectById(entity.getId());
        return assembleVOList(elder, List.of(saved != null ? saved : entity)).get(0);
    }

    /**
     * 查询指定老人的历史辅助评估记录（按评估时间倒序、ID倒序）
     */
    public List<AssessmentVO> listByElder(Long elderId, LoginUser loginUser) {
        ElderProfile elder = familyRelationService.assertCanOperateElder(elderId, loginUser);

        List<NeedAssessment> records = needAssessmentMapper.selectList(
                new LambdaQueryWrapper<NeedAssessment>()
                        .eq(NeedAssessment::getElderId, elderId)
                        .orderByDesc(NeedAssessment::getAssessedAt)
                        .orderByDesc(NeedAssessment::getId));
        return assembleVOList(elder, records);
    }

    /**
     * 查询指定老人最近一次辅助评估记录（无记录时返回 null）
     */
    public AssessmentVO getLatestByElder(Long elderId, LoginUser loginUser) {
        ElderProfile elder = familyRelationService.assertCanOperateElder(elderId, loginUser);

        NeedAssessment latest = needAssessmentMapper.selectOne(
                new LambdaQueryWrapper<NeedAssessment>()
                        .eq(NeedAssessment::getElderId, elderId)
                        .orderByDesc(NeedAssessment::getAssessedAt)
                        .orderByDesc(NeedAssessment::getId)
                        .last("LIMIT 1"));
        if (latest == null) {
            return null;
        }
        return assembleVOList(elder, List.of(latest)).get(0);
    }

    private List<AssessmentVO> assembleVOList(ElderProfile elder, List<NeedAssessment> records) {
        if (records == null || records.isEmpty()) {
            return Collections.emptyList();
        }

        Set<Long> assessorIds = records.stream()
                .map(NeedAssessment::getAssessorUserId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<Long, SysUser> assessorMap = assessorIds.isEmpty()
                ? Collections.emptyMap()
                : sysUserMapper.selectBatchIds(assessorIds).stream()
                .collect(Collectors.toMap(SysUser::getId, Function.identity(), (a, b) -> a));

        CommunityInfo community = elder.getCommunityId() != null
                ? communityInfoMapper.selectById(elder.getCommunityId())
                : null;
        String communityName = community != null ? community.getCommunityName() : "";

        return records.stream().map(record -> {
            SysUser assessor = assessorMap.get(record.getAssessorUserId());
            int adl = record.getAdlScore() != null ? record.getAdlScore() : ADL_MAX;
            int risk = record.getLivingRiskScore() != null ? record.getLivingRiskScore() : RISK_MIN;
            int social = record.getSocialSupportScore() != null ? record.getSocialSupportScore() : SOCIAL_MIN;

            return AssessmentVO.builder()
                    .id(record.getId())
                    .elderId(elder.getId())
                    .elderCode(elder.getElderCode())
                    .elderName(elder.getName())
                    .livingStatus(elder.getLivingStatus())
                    .communityId(elder.getCommunityId())
                    .communityName(communityName)
                    .assessorUserId(record.getAssessorUserId())
                    .assessorName(assessor != null ? assessor.getRealName() : "未知评估员")
                    .adlScore(adl)
                    .livingRiskScore(risk)
                    .socialSupportScore(social)
                    .compositeScore(calculateCompositeScore(adl, risk, social))
                    .suggestedLevel(record.getSuggestedLevel())
                    .recommendedServices(record.getRecommendedServices())
                    .recommendedServiceList(parseServiceList(record.getRecommendedServices()))
                    .assessmentNote(record.getAssessmentNote())
                    .assessedAt(record.getAssessedAt())
                    .disclaimer(NON_MEDICAL_DISCLAIMER)
                    .createTime(record.getCreateTime())
                    .build();
        }).toList();
    }

    private List<String> parseServiceList(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Collections.emptyList();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    private boolean hasRole(LoginUser loginUser, String roleCode) {
        return SecurityScopeUtils.hasRole(loginUser, roleCode);
    }
}
