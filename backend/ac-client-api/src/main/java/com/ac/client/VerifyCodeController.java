package com.ac.client;
import com.ac.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/auth")
public class VerifyCodeController {
  private final VerifyCodeService svc;
  public VerifyCodeController(VerifyCodeService svc) { this.svc = svc; }

  @GetMapping("/verify-switches")
  public ApiResponse<Object> switches() { return ApiResponse.ok(svc.switches()); }

  @PostMapping("/send-code")
  public ApiResponse<Object> send(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String ip = req.getHeader("X-Real-IP") != null ? req.getHeader("X-Real-IP") : req.getRemoteAddr();
    return ApiResponse.ok(svc.sendCode(str(body.get("scene")), str(body.get("channel")), str(body.get("target")), ip)); }

  private static String str(Object v) { return v == null ? null : String.valueOf(v); }
}
