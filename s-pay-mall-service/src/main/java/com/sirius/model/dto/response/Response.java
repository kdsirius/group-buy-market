package com.sirius.model.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应体。code=0000 视为成功；data 泛型随接口而变；
 * 作为对外协议类，字段增减都是兼容性事件。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Response<T> implements Serializable {
    private static final long serialVersionUID = 7000723935764546321L;

    /** 响应码，见 ResponseCode */
    private String code;
    /** 描述信息 */
    private String info;
    /** 业务数据 */
    private T data;
}
