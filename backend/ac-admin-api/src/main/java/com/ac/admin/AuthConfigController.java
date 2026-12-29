package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/b/auth-config")
public class AuthConfigController {
  private final AuthTtlService svc;
  private final AuditWriter audit;
  public AuthConfigController(AuthTtlService svc, AuditWriter audit) { this.svc = svc; this.audit = audit; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<Object> get() { return ApiResponse.ok(svc.info()); }

  @PutMapping("")
  @Requires("config:write")
  public ApiResponse<Object> update(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    Integer cNew = body.get("cTtlSeconds") == null ? null : Integer.valueOf(String.valueOf(body.get("cTtlSeconds")));
    Integer bNew = body.get("bTtlSeconds") == null ? null : Integer.valueOf(String.valueOf(body.get("bTtlSeconds")));
    String err = svc.update(cNew, bNew);
    if (err != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "auth_ttl:update", "config", "sys_auth_config", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(svc.info()); }
}
