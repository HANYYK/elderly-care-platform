package com.yilin.elderlycare.module.staff.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.constant.RoleCode;
import com.yilin.elderlycare.common.exception.BusinessException;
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
    public Long createSkill(ServiceSkillCreateRequest request) {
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
    public void updateSkill(Long id, ServiceSkillUpdateRequest request) {
        ServiceSkill existing = serviceSkillMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "技能标签不存在");
        }

        if (StringUtils.hasText(request.getSkillCode())) {
            String nextCode = request.getSkillCode().trim().toUpperCase(Locale.ROOT);
            if (!nextCode.equals(existing.getSkillCode())) {
                if (serviceSkillMapper.countServiceItemRefsBySkillCode(existing.getSkillCode()) > 0) {
                    throw new BusinessException(ResultCode.CONFLICT, "该技能已被服务项目引用，无法修改编码");
                }
                if (serviceSkillMapper.countAllBySkillCodeExcludeId(nextCode, id) > 0) {
                    throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
                }
                existing.setSkillCode(nextCode);
            }
        }

        if (Integer.valueOf(0).equals(request.getStatus())
                && serviceSkillMapper.countServiceItemRefsBySkillCode(existing.getSkillCode()) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "该技能已被服务项目引用，无法停用");
        }

        existing.setSkillName(request.getSkillName().trim());
        existing.setDescription(StringUtils.hasText(request.getDescription()) ? request.getDescription().trim() : null);
        existing.setStatus(request.getStatus());

        try {
            serviceSkillMapper.updateById(existing);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "技能编码已存在");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSkill(Long id) {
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
