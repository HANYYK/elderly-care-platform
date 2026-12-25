package com.yilin.elderlycare.module.order.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 上门签到请求体（签到照片为必填服务凭证，经纬度为可选定位参考）
 */
@Data
public class CheckInRequest {
    private Boolean arrivalConfirmed;


    /** 服务端上传接口返回的图片 fileKey（必填，在 Service 层校验并给出明确中文提示） */
    @Size(max = 128, message = "签到照片标识长度非法")
    private String checkInPhotoKey;

    /** 签到经度（可选，范围 -180 ~ 180） */
    private BigDecimal lng;

    /** 签到纬度（可选，范围 -90 ~ 90） */
    private BigDecimal lat;

    @Size(max = 255, message = "签到备注长度不能超过255个字符")
    private String remark;
}
