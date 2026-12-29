package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** 旧版 M1 短信 mock 登录接口已停用（曾返回 mockCode，存在被用于绕过验证码登录的风险）。
 *  新版「手机号 + 短信验证码」登录请使用 /api/c/auth/send-code + /api/c/account/login-code。 */
@RestController
@RequestMapping("/api/c/auth")
public class SmsAuthController {
  @PostMapping("/sms/send")
  public ApiResponse<Object> send(@RequestBody(required = false) Map<String,Object> body) {
    return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "旧版短信登录接口已停用，请使用新版「验证码登录」"); }
  @PostMapping("/sms/verify")
  public ApiResponse<Object> verify(@RequestBody(required = false) Map<String,Object> body) {
    return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "旧版短信登录接口已停用，请使用新版「验证码登录」"); }
  @GetMapping("/me")
  public ApiResponse<Object> me() {
    return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "旧版短信登录接口已停用"); }
}
