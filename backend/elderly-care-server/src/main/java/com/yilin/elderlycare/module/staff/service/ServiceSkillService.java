package com.yilin.elderlycare.module.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.common.security.SecurityScopeUtils;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillCreateRequest;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillUpdateRequest;
import com.yilin.elderlycare.module.staff.dto.ServiceSkillVO;
import com.yilin.elderlycare.module.staff.entity.ServiceSkill;
import com.yilin.elderlycare.module.staff.mapper.ServiceSkillMapper;
import com.yilin.elderlycare.security.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/**
 * 服务技能标签字典业务服务
 */
@Service
@RequiredArgsConstructor
public class ServiceSkillService {

    private final ServiceSkillMapper serviceSkillMapper;

    public List<ServiceSkillVO> listSkills(boolean includeDisabled, String keyword, LoginUser loginUser) {
        if (includeDisabled && !hasSkillManageViewPermission(loginUser)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看停用状态的技能字典");
        }

        LambdaQueryWrapper<ServiceSkill> wrapper = new LambdaQueryWrapper<>();
        if (!includeDisabled) {
            wrapper.eq(ServiceSkill::getStatus, 1);
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            wrapper.and(w -> w.like(ServiceSkill::getSkillName, kw)
                    .or().like(ServiceSkill::getSkillCode, kw)
                    .or().like(ServiceSkill::getDescription, kw));
        }
        wrapper.orderByAsc(ServiceSkill::getId);

        return serviceSkillMapper.selectList(wrapper).stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createSkill(ServiceSkillCreateRequest request, LoginUser loginUser) {
        assertCanManageSkills(loginUser);
        String code = request.getSkillCode().trim().toUpperCase(Locale.ROOT);
        if (serviceSkillMapper.countAllBySkillCode(code) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
        }

        ServiceSkill entity = new ServiceSkill();
        entity.setSkillCode(code);
        entity.setSkillName(request.getSkillName().trim());
        entity.setDescription(StringUtils.hasText(request.getDescription()) ? request.getDescription().trim() : null);
        entity.setStatus(request.getStatus() != null ? request.getStatus() : 1);

        try {
            serviceSkillMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
        }
        return entity.getId();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateSkill(Long id, ServiceSkillUpdateRequest request, LoginUser loginUser) {
        assertCanManageSkills(loginUser);
        ServiceSkill existing = serviceSkillMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "技能标签不存在");
        }

        String targetCode = existing.getSkillCode();
        if (StringUtils.hasText(request.getSkillCode())) {
            String nextCode = request.getSkillCode().trim().toUpperCase(Locale.ROOT);
            if (!nextCode.equals(existing.getSkillCode())) {
                if (serviceSkillMapper.countServiceItemRefsBySkillCode(existing.getSkillCode()) > 0) {
                    throw new BusinessException(ResultCode.CONFLICT, "该技能已被服务项目引用，无法修改编码");
                }
                if (serviceSkillMapper.countAllBySkillCodeExcludeId(nextCode, id) > 0) {
                    throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
                }
                targetCode = nextCode;
            }
        }

        if (Integer.valueOf(0).equals(request.getStatus())
                && serviceSkillMapper.countServiceItemRefsBySkillCode(targetCode) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该技能已被服务项目引用，无法停用");
        }

        String desc = StringUtils.hasText(request.getDescription()) ? request.getDescription().trim() : null;
        LambdaUpdateWrapper<ServiceSkill> updateWrapper = new LambdaUpdateWrapper<ServiceSkill>()
                .eq(ServiceSkill::getId, id)
                .set(ServiceSkill::getSkillCode, targetCode)
                .set(ServiceSkill::getSkillName, request.getSkillName().trim())
                .set(ServiceSkill::getDescription, desc)
                .set(request.getStatus() != null, ServiceSkill::getStatus, request.getStatus())
                .set(ServiceSkill::getUpdateTime, LocalDateTime.now());

        try {
            serviceSkillMapper.update(null, updateWrapper);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSkill(Long id, LoginUser loginUser) {
        assertCanManageSkills(loginUser);
        ServiceSkill existing = serviceSkillMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "技能标签不存在");
        }
        long itemRefs = serviceSkillMapper.countServiceItemRefsBySkillCode(existing.getSkillCode());
        long staffRefs = serviceSkillMapper.countStaffRelRefsBySkillId(id);
        if (itemRefs > 0 || staffRefs > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该技能已被引用，无法删除");
        }
        serviceSkillMapper.deleteById(id);
    }

    private void assertCanManageSkills(LoginUser loginUser) {
        if (!SecurityScopeUtils.isBuiltinAdmin(loginUser)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅内置管理员可维护全局技能字典");
        }
    }

    private boolean hasSkillManageViewPermission(LoginUser loginUser) {
        if (loginUser == null) {
            return false;
        }
        if (loginUser.getRoles() != null && loginUser.getRoles().contains(RoleCode.AREA_ADMIN)) {
            return true;
        }
        return loginUser.getPermissions() != null && loginUser.getPermissions().contains("staff:profile:list");
    }

    private ServiceSkillVO toVO(ServiceSkill entity) {
        ServiceSkillVO vo = new ServiceSkillVO();
        vo.setId(entity.getId());
        vo.setSkillCode(entity.getSkillCode());
        vo.setSkillName(entity.getSkillName());
        vo.setDescription(entity.getDescription());
        vo.setStatus(entity.getStatus());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
