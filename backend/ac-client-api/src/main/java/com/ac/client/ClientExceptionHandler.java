
package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
@RestControllerAdvice(basePackages = "com.ac.client")
public class ClientExceptionHandler {
  private static final Logger log = LoggerFactory.getLogger(ClientExceptionHandler.class);
  @ExceptionHandler(BizException.class)
  public ApiResponse<Object> biz(BizException e) { return ApiResponse.fail(e.code, e.getMessage()); }
  @ExceptionHandler(Exception.class)
  @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
  public ApiResponse<Object> sys(Exception e) { log.error("unhandled client exception", e); return ApiResponse.fail(ErrorCode.SYSTEM.code, ErrorCode.SYSTEM.message); }
}

