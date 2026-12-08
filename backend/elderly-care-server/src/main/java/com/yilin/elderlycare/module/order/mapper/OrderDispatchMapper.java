package com.yilin.elderlycare.module.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.order.entity.OrderDispatch;
import org.apache.ibatis.annotations.Mapper;

/**
 * 服务订单派单记录 Mapper
 */
@Mapper
public interface OrderDispatchMapper extends BaseMapper<OrderDispatch> {
}
