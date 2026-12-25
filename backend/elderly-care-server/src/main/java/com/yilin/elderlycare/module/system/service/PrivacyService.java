package com.yilin.elderlycare.module.system.service;

import com.yilin.elderlycare.security.LoginUser;
import com.yilin.elderlycare.common.api.ResultCode;
import com.yilin.elderlycare.common.exception.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PrivacyService {
    private final JdbcTemplate db;

    public static String name(String value) {
        return value==null || value.isBlank()?value:value.substring(0,1)+"**";
    }
    public static String phone(String value) {
        if(value==null || value.isBlank()) return value;
        return value.length()<8 ? "****" : value.substring(0,3)+"****"+value.substring(value.length()-4);
    }
    public void access(LoginUser actor,Long community,String action,Long id) {
        db.update("INSERT INTO sys_sensitive_access_log(actor_id,community_id,action_code,object_id) VALUES(?,?,?,?)",
            actor.getUserId(),community,action,id);
    }
    public void export(LoginUser actor,Long community,String action,long count) {
        var context=(org.springframework.web.context.request.ServletRequestAttributes)
            org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes();
        String purpose=context.getRequest().getHeader("X-Export-Purpose");
        if(purpose==null || !java.util.Set.of("FOLLOW_UP","SCHEDULING","REPORT").contains(purpose))
            throw new BusinessException(ResultCode.BAD_REQUEST,"请先选择导出用途");
        if(count>5000) throw new BusinessException(ResultCode.BAD_REQUEST,"导出上限5000条，请缩小范围");
        db.update("INSERT INTO sys_sensitive_access_log(actor_id,community_id,action_code,purpose,row_count_exported) VALUES(?,?,?,?,?)",
            actor.getUserId(),actor.getRoles().contains("DISPATCHER")?actor.getCommunityId():community,action,purpose,count);
    }
}
