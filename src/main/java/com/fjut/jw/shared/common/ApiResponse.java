package com.fjut.jw.shared.common;

/**
 * 全系统统一返回体:{ code, message, data }。
 * code=0 表示成功;业务失败返回 HTTP 200 且 code 非 0;未认证 401,越权 403,系统异常 500(见 LA-01 接口规范)。
 */
public record ApiResponse<T>(int code, String message, T data) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "OK", data);
    }

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(0, "OK", null);
    }

    public static <T> ApiResponse<T> fail(ErrorCode error) {
        return new ApiResponse<>(error.getCode(), error.getMessage(), null);
    }

    public static <T> ApiResponse<T> fail(int code, String message) {
        return new ApiResponse<>(code, message, null);
    }
}
