package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.ForbiddenException;
import com.ac.security.JwtException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 统一异常出口：错误文案固定，绝不回显任何输入值（等保/渗透：防错误信息泄露） */
@RestControllerAdvice(basePackages = "com.ac.admin")
public class GlobalExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
  @ExceptionHandler(ForbiddenException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  public ApiResponse<Object> forbidden(ForbiddenException e) {
    return ApiResponse.fail(ErrorCode.FORBIDDEN.code, ErrorCode.FORBIDDEN.message); }
  @ExceptionHandler(JwtException.class)
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  public ApiResponse<Object> unauthorized(JwtException e) {
    return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message); }
  @ExceptionHandler(Exception.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  public ApiResponse<Object> system(Exception e) {
    log.error("unhandled exception", e); // 服务端留全栈，客户端只给通用文案
    return ApiResponse.fail(ErrorCode.SYSTEM.code, ErrorCode.SYSTEM.message); }
}
