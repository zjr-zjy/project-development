package com.fjut.jw.shared.internal.web.dto;

/**
 * CSRF Token 响应:前端登录前先取一次,确保 XSRF-TOKEN Cookie 存在。
 */
public record CsrfTokenDto(String token, String headerName) {
}
