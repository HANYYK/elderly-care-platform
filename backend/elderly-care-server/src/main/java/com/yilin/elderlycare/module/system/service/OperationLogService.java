package com.yilin.elderlycare.module.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yilin.elderlycare.common.api.PageResult;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import com.yilin.elderlycare.module.system.dto.OperationLogQueryRequest;
import com.yilin.elderlycare.module.system.dto.OperationLogVO;
import com.yilin.elderlycare.module.system.entity.SysOperationLog;
import com.yilin.elderlycare.module.system.entity.SysUser;
import com.yilin.elderlycare.module.system.mapper.SysOperationLogMapper;
import com.yilin.elderlycare.module.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 操作审计日志只读查询服务
 */
@Service
@RequiredArgsConstructor
public class OperationLogService {

    private final SysOperationLogMapper sysOperationLogMapper;
    private final SysUserMapper sysUserMapper;

    /**
     * 分页查询操作审计日志（按操作时间与主键倒序）
     */
    public PageResult<OperationLogVO> pageLogs(OperationLogQueryRequest query) {
        OperationLogQueryRequest safeQuery = query != null ? query : new OperationLogQueryRequest();

        if (safeQuery.getSuccess() != null && safeQuery.getSuccess() != 0 && safeQuery.getSuccess() != 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "操作结果筛选值非法");
        }
        if (safeQuery.getDateFrom() != null
                && safeQuery.getDateTo() != null
                && safeQuery.getDateFrom().isAfter(safeQuery.getDateTo())) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "开始日期不能晚于结束日期");
        }

        long safePageNum = Math.max(1L, safeQuery.getPageNum());
        long safePageSize = Math.min(100L, Math.max(1L, safeQuery.getPageSize()));

        LambdaQueryWrapper<SysOperationLog> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(safeQuery.getModule())) {
            wrapper.eq(SysOperationLog::getModule, safeQuery.getModule().trim());
        }
        if (StringUtils.hasText(safeQuery.getAction())) {
            wrapper.like(SysOperationLog::getAction, safeQuery.getAction().trim());
        }
        if (StringUtils.hasText(safeQuery.getUsername())) {
            wrapper.like(SysOperationLog::getUsername, safeQuery.getUsername().trim());
        }
        if (safeQuery.getDateFrom() != null) {
            wrapper.ge(SysOperationLog::getCreateTime, safeQuery.getDateFrom().atStartOfDay());
        }
        if (safeQuery.getDateTo() != null) {
            // 使用次日零点开区间避免 MySQL DATETIME(0) 对 23:59:59.999999999 进位产生跨日误差
            wrapper.lt(SysOperationLog::getCreateTime, safeQuery.getDateTo().plusDays(1).atStartOfDay());
        }
        if (safeQuery.getSuccess() != null) {
            wrapper.eq(SysOperationLog::getSuccess, safeQuery.getSuccess());
        }
        wrapper.orderByDesc(SysOperationLog::getCreateTime)
                .orderByDesc(SysOperationLog::getId);

        Page<SysOperationLog> page = sysOperationLogMapper.selectPage(new Page<>(safePageNum, safePageSize), wrapper);
        List<SysOperationLog> entities = page.getRecords();
        if (entities.isEmpty()) {
            return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), Collections.emptyList());
        }

        // 批量加载操作人真实姓名，避免分页结果逐条回表产生 N+1 查询
        Map<Long, String> realNameMap = loadUserRealNames(entities);
        List<OperationLogVO> records = entities.stream()
                .map(entity -> toVO(entity, realNameMap))
                .toList();
        return new PageResult<>(page.getTotal(), page.getCurrent(), page.getSize(), records);
    }

    private Map<Long, String> loadUserRealNames(List<SysOperationLog> entities) {
        Set<Long> userIds = entities.stream()
                .map(SysOperationLog::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> realNameMap = new HashMap<>();
        for (SysUser user : sysUserMapper.selectByIds(userIds)) {
            if (user != null && user.getId() != null) {
                realNameMap.put(user.getId(), user.getRealName());
            }
        }
        return realNameMap;
    }

    private OperationLogVO toVO(SysOperationLog entity, Map<Long, String> realNameMap) {
        String realName = entity.getUserId() != null ? realNameMap.get(entity.getUserId()) : null;
        return OperationLogVO.builder()
                .id(entity.getId())
                .module(entity.getModule())
                .action(entity.getAction())
                .username(entity.getUsername())
                .realName(realName)
                .requestUri(entity.getRequestUri())
                .requestMethod(entity.getRequestMethod())
                .ip(entity.getClientIp())
                .success(entity.getSuccess())
                .errorMsg(entity.getErrorMessage())
                .costMs(entity.getCostMs())
                .createTime(entity.getCreateTime())
                .build();
    }
}
