package com.yilin.elderlycare.module.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yilin.elderlycare.module.file.entity.SysFileUpload;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 服务凭证文件上传元数据 Mapper
 */
@Mapper
public interface SysFileUploadMapper extends BaseMapper<SysFileUpload> {

    /**
     * 原子单次绑定签到凭证文件至服务订单（校验上传者归属且尚未被其他订单绑定）
     */
    @Update("""
            UPDATE sys_file_upload
            SET biz_id = #{orderId},
                biz_type = 'EXECUTION_CHECKIN',
                update_time = NOW()
            WHERE file_key = #{fileKey}
              AND uploader_user_id = #{uploaderUserId}
              AND biz_id IS NULL
              AND deleted = 0
            """)
    int bindFileToOrderAtomically(@Param("fileKey") String fileKey,
                                  @Param("orderId") Long orderId,
                                  @Param("uploaderUserId") Long uploaderUserId);
}
