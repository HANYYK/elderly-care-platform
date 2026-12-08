package com.yilin.elderlycare.module.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.order.entity.ServiceExecutionRecord;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服务执行过程记录 Mapper
 */
@Mapper
public interface ServiceExecutionRecordMapper extends BaseMapper<ServiceExecutionRecord> {
}
