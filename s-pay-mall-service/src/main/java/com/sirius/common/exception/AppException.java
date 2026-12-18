package com.sirius.common.exception;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 业务异常。code 对应 ResponseCode；运行时异常，不强迫调用方到处 try-catch，
 * 由最外层（trigger 的 Controller）统一兜住转成 Response。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class AppException extends RuntimeException {
    private static final long serialVersionUID = 5317680961212299217L;

    /**
     * 异常码
     */
    private String code;
    /**
     * 异常信息
     */
    private String info;

    public AppException(String code) {
        this.code = code;
    }

    public AppException(String code, Throwable cause) {
        this.code = code;
        super.initCause(cause);
    }


    public AppException(String code, String message) {
        super(message);
        this.code = code;
        this.info = message;
    }

    public AppException(String code, String message, Throwable cause) {
        this.code = code;
        this.info = message;
        super.initCause(cause);
    }

    @Override
    public String toString() {
        return "AppException{" +
                "code='" + code + '\'' +
                ", info='" + info + '\'' +
                '}';
    }
}
