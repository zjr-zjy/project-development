package com.fjut.jw.shared.common;

/**
 * 业务异常:由 GlobalExceptionHandler 统一转换为 { code, message, data },HTTP 状态按错误码规则返回。
 * 业务模块禁止把数据库实体作为接口返回值,异常同理:抛错误码,不抛内部细节。
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
