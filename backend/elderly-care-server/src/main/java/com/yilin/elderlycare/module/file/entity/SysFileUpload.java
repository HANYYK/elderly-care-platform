package com.yilin.elderlycare.module.file.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.yilin.elderlycare.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 服务凭证文件上传元数据与上传者归属持久化实体（对应 V4 增量表 sys_file_upload）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_file_upload")
public class SysFileUpload extends BaseEntity {

    /** 服务端生成的 32 位 UUID 不可枚举文件标识 */
    private String fileKey;

    /** 上传人用户 ID */
    private Long uploaderUserId;

    /** 相对上传根目录路径（如 20261209/uuid.jpg，绝不存服务器绝对路径） */
    private String relativePath;

    /** 实测图片 MIME 类型 */
    private String contentType;

    /** 文件字节大小 */
    private Long fileSize;

    /** 业务归属类型（默认 EXECUTION_CHECKIN） */
    private String bizType;

    /** 关联业务主键 ID（签到成功后回填 service_order.id） */
    private Long bizId;
}
