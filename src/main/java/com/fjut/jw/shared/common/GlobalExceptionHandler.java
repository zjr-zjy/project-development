package com.fjut.jw.shared.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局异常处理:业务异常按错误码返回,参数校验返回字段级错误,其余一律 9001 通用提示。
 * 系统异常只记日志,不把堆栈/内部细节返回给前端。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException e) {
        ErrorCode error = e.getErrorCode();
        // 带详情时(如锁定剩余时间)用详情覆盖默认文案
        String message = e.getMessage() != null ? e.getMessage() : error.getMessage();
        return ResponseEntity.status(error.getHttpStatus())
                .body(ApiResponse.fail(error.getCode(), message));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Map<String, String>>> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : e.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }
        ErrorCode error = ErrorCode.PARAM_INVALID;
        return ResponseEntity.status(error.getHttpStatus())
                .body(new ApiResponse<>(error.getCode(), error.getMessage(), fields));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception e) {
        ErrorCode error = ErrorCode.PARAM_INVALID;
        return ResponseEntity.status(error.getHttpStatus())
                .body(ApiResponse.fail(error.getCode(), "请求参数格式不正确"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public Object handleNotFound(NoResourceFoundException e) {
        // 部署补充(LE-02 同源部署):前端为 history 路由,非 /api 路径的静态 404 转发 SPA 入口,
        // 使 /admin/users 等前端路由刷新可用;/api 仍按 JSON 404 返回,不破坏接口语义
        if (e.getResourcePath() != null && !e.getResourcePath().startsWith("api/")) {
            return new ModelAndView("forward:/index.html");
        }
        return ResponseEntity.status(404).body(ApiResponse.fail(404, "接口不存在"));
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(
            org.springframework.security.access.AccessDeniedException e) {
        // 方法级 @PreAuthorize 拒绝:按错误码表 1005 越权返回 403,不落入系统异常兜底
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.fail(ErrorCode.FORBIDDEN));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        log.error("系统异常", e);
        ErrorCode error = ErrorCode.SYSTEM_ERROR;
        return ResponseEntity.status(error.getHttpStatus())
                .body(ApiResponse.fail(error));
    }
}
