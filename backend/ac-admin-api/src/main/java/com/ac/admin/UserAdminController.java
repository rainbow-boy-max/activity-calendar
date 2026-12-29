package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/b")
public class UserAdminController {
  private final UserStore users;
  private final Argon2idHasher argon2;
  private final TokenRegistry registry;
  private final AuditWriter audit;
  private final org.springframework.jdbc.core.JdbcTemplate db;
  public UserAdminController(UserStore users, Argon2idHasher argon2, TokenRegistry registry, AuditWriter audit, org.springframework.jdbc.core.JdbcTemplate db) {
    this.users = users; this.argon2 = argon2; this.registry = registry; this.audit = audit; this.db = db; }
  @PostMapping("/users")
  @Requires("user:create")
  public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String username = (String) body.get("username");
    String password = (String) body.get("password");
    @SuppressWarnings("unchecked") List<String> roles = (List<String>) body.getOrDefault("roles", List.of());
    String pwErr = PasswordPolicy.validate(password);
    if (username == null || username.isBlank() || pwErr != null || roles.isEmpty())
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "参数不合规");
    if (users.byUsername(username).isPresent())
      return ApiResponse.fail(ErrorCode.DUPLICATE.code, "用户名已存在");
    AdminPrincipal actor = (AdminPrincipal) req.getAttribute("principal");
    long id = users.createUser(username, argon2.hash(password));
    for (String r : roles) users.assignRole(id, r);
    registry.bumpVersion(String.valueOf(id));
    audit.write(Long.parseLong(actor.userId()), actor.role(), "user:create", "user", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("id", id)); }
  @GetMapping("/users")
  @Requires("user:read")
  public ApiResponse<List<Map<String,Object>>> list(HttpServletRequest req) {
    AdminPrincipal actor = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(actor.userId()), actor.role(), "user:read", "user", "list", 0, ip(req), null, null);
    List<Map<String,Object>> out = new ArrayList<>();
    for (String r : List.of("SYS_ADMIN", "SEC_ADMIN", "AUD_ADMIN", "ACT_EDITOR", "REG_REVIEWER", "DATA_ANALYST"))
      out.add(Map.of("role", r));
    return ApiResponse.ok(out); }
  @PostMapping("/users/{id}/password")
  @Requires("user:update")
  public ApiResponse<Object> resetPassword(@PathVariable long id, @RequestBody Map<String,String> body, HttpServletRequest req) {
    String pwErr = PasswordPolicy.validate(body.get("password"));
    if (pwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "参数不合规");
    if (users.byId(id).isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "用户不存在");
    users.updatePassword(id, argon2.hash(body.get("password")));
    registry.bumpVersion(String.valueOf(id)); // 旧 token 全失效（等保：口令变更后旧会话失效）
    AdminPrincipal actor = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(actor.userId()), actor.role(), "user:password-reset", "user", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(null); }
  @GetMapping("/audit/logs")
  @Requires("audit:read")
  public ApiResponse<List<Map<String,Object>>> auditLogs(HttpServletRequest req) {
    AdminPrincipal actor = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(actor.userId()), actor.role(), "audit:read", "audit", "recent", 0, ip(req), null, null);
    return ApiResponse.ok(db.queryForList("SELECT ts, actor_role, action, target_type, target_id, result, ip FROM sec_audit_log ORDER BY id DESC LIMIT 100")); }
  private static String ip(HttpServletRequest req) { String x = req.getHeader("X-Real-IP");
    return x != null ? x : req.getRemoteAddr(); }
}
