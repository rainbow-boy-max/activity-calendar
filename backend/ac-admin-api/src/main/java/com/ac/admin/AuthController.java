package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.*;
import jakarta.servlet.http.HttpServletRequest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/b/auth")
public class AuthController {
  private final UserStore users;
  private final Argon2idHasher argon2;
  private final Totp totp;
  private final JwtService jwt;
  private final TokenRegistry registry;
  private final LockoutService lockout;
  private final AuditWriter audit;
  private final AuthTtlService authTtl;
  private final SecureRandom rnd = new SecureRandom();
  private final Map<String, Long> challenges = new ConcurrentHashMap<>();
  private final Map<Long, String> pendingMfa = new ConcurrentHashMap<>(); // userId -> 待激活密钥
  public AuthController(UserStore users, Argon2idHasher argon2, Totp totp, JwtService jwt,
                        TokenRegistry registry, LockoutService lockout, AuditWriter audit, AuthTtlService authTtl) {
    this.users = users; this.argon2 = argon2; this.totp = totp; this.jwt = jwt;
    this.registry = registry; this.lockout = lockout; this.audit = audit; this.authTtl = authTtl; }

  @PostMapping("/bootstrap")
  public synchronized ApiResponse<Map<String,Object>> bootstrap(@RequestBody Map<String,String> body, HttpServletRequest req) {
    if (users.anyEnabledAdmin()) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "系统已有管理员，bootstrap 已关闭");
    String username = body.get("username");
    String password = body.get("password");
    String pwErr = PasswordPolicy.validate(password);
    if (username == null || username.isBlank() || pwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "参数不合规");
    long id = users.createUser(username, argon2.hash(password));
    users.assignRole(id, "SYS_ADMIN");
    Totp.Base32Key key = randomKey();
    users.setMfa(id, "TOTP", key.toBase32());
    users.markPwdUpdated(id);
    audit.write(id, "SYS_ADMIN", "auth:bootstrap", "user", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("userId", id, "totpSecretOnce", key.toBase32())); }

  @PostMapping("/login")
  public ApiResponse<Map<String,Object>> login(@RequestBody Map<String,String> body, HttpServletRequest req) {
    String username = body.get("username");
    if (lockout.isLocked(username)) {
      audit.write(0, "-", "auth:login-locked", "user", mask(username), 1, ip(req), null, null);
      return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "已锁定，请 " + lockout.lockedForSeconds(username) + "s 后重试"); }
    UserStore.User u = users.byUsername(username == null ? "" : username).orElse(null);
    boolean ok = u != null && u.status() == 1 && argon2.verify(body.get("password") == null ? "" : body.get("password"), u.passwordHash());
    if (!ok) {
      lockout.recordFail(username == null ? "" : username);
      audit.write(u == null ? 0 : u.id(), "-", "auth:login-fail", "user", mask(username), 1, ip(req), null, null);
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "用户名或口令错误"); }
    lockout.reset(username);
    boolean mustChange = users.pwdUpdatedAtIsNull(u.id());
    boolean enrolled = "TOTP".equals(u.mfaType());
    if (enrolled) {
      String nonce = UUID.randomUUID().toString(); challenges.put(nonce, u.id());
      return ApiResponse.ok(Map.of("mfaRequired", true, "challenge", nonce,
          "mustChangePassword", mustChange, "mustEnrollMfa", false)); }
    // 未绑定双因子：发受限 token（menr=true），强制先绑定
    return ApiResponse.ok(Map.of("mfaRequired", false,
        "token", jwt.issue(String.valueOf(u.id()), String.join(",", users.rolesOf(u.id())), "b", registry.tokenVersion(String.valueOf(u.id())), mustChange, true, authTtl.bTtl()),
        "mustChangePassword", mustChange, "mustEnrollMfa", true)); }

  @PostMapping("/mfa")
  public ApiResponse<Map<String,Object>> mfa(@RequestBody Map<String,String> body, HttpServletRequest req) {
    String nonce = body.get("challenge");
    Long uid = nonce == null ? null : challenges.remove(nonce);
    if (uid == null) return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "挑战已过期");
    UserStore.User u = users.byId(uid).orElse(null);
    Totp.Base32Key key = u == null || u.mfaSecret() == null ? null : Totp.Base32Key.fromBase32(u.mfaSecret());
    if (key == null || !totp.verify(key, body.get("code"), System.currentTimeMillis() / 1000)) {
      audit.write(uid, "-", "auth:mfa-fail", "user", String.valueOf(uid), 1, ip(req), null, null);
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "动态码错误"); }
    boolean mustChange = users.pwdUpdatedAtIsNull(uid);
    audit.write(uid, String.join(",", users.rolesOf(uid)), "auth:login-ok", "user", String.valueOf(uid), 0, ip(req), null, null);
    users.recordLogin(uid, ip(req));
    String role = String.join(",", users.rolesOf(uid));
    return ApiResponse.ok(Map.of("token", jwt.issue(String.valueOf(uid), role, "b", registry.tokenVersion(String.valueOf(uid)), mustChange, false, authTtl.bTtl()),
        "role", role, "mustChangePassword", mustChange, "mustEnrollMfa", false)); }

  /** 登录后（或未绑定双因子首次登录）修改口令；成功后发新 token（menr 状态保留） */
  @PostMapping("/password")
  public ApiResponse<Map<String,Object>> changePassword(@RequestBody Map<String,String> body, HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    if (p == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    long uid = Long.parseLong(p.userId());
    UserStore.User u = users.byId(uid).orElse(null);
    if (u == null || !argon2.verify(body.get("oldPassword") == null ? "" : body.get("oldPassword"), u.passwordHash()))
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "原口令错误");
    String pwErr = PasswordPolicy.validate(body.get("newPassword"));
    if (pwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, pwErr);
    users.updatePassword(uid, argon2.hash(body.get("newPassword")));
    registry.bumpVersion(String.valueOf(uid));
    boolean enrolled = "TOTP".equals(u.mfaType());
    audit.write(uid, p.role(), "auth:password-change", "user", String.valueOf(uid), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("token", jwt.issue(String.valueOf(uid), p.role(), "b", registry.tokenVersion(String.valueOf(uid)), false, !enrolled, authTtl.bTtl()),
        "mustEnrollMfa", !enrolled)); }

  /** 绑定双因子第一步：生成密钥，一次性展示 */
  @PostMapping("/mfa/enroll")
  public ApiResponse<Map<String,Object>> enroll(HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    Totp.Base32Key key = randomKey();
    pendingMfa.put(uid, key.toBase32());
    return ApiResponse.ok(Map.of("totpSecretOnce", key.toBase32(),
        "otpauth", "otpauth://totp/AC:" + p.username() + "?secret=" + key.toBase32() + "&issuer=ActivitySystem")); }

  /** 绑定双因子第二步：用动态码激活 */
  @PostMapping("/mfa/activate")
  public ApiResponse<Map<String,Object>> activate(@RequestBody Map<String,String> body, HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    String secret = pendingMfa.remove(uid);
    if (secret == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先获取密钥");
    Totp.Base32Key key = Totp.Base32Key.fromBase32(secret);
    if (!totp.verify(key, body.get("code"), System.currentTimeMillis() / 1000))
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "动态码错误，绑定未完成");
    users.setMfa(uid, "TOTP", secret);
    audit.write(uid, p.role(), "auth:mfa-enroll", "user", String.valueOf(uid), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("token", jwt.issue(String.valueOf(uid), p.role(), "b", registry.tokenVersion(String.valueOf(uid)), false, false, authTtl.bTtl()), "bound", true)); }

  @PostMapping("/logout")
  public ApiResponse<Object> logout(HttpServletRequest req) {
    String auth = req.getHeader("Authorization");
    if (auth != null && auth.startsWith("Bearer ")) {
      try { JwtService.Claims c = jwt.parse(auth.substring(7), "b"); registry.revoke(c.jti);
        audit.write(Long.parseLong(c.sub), c.role, "auth:logout", "session", c.jti, 0, ip(req), null, null);
      } catch (Exception ignored) { } }
    return ApiResponse.ok(null); }

  @GetMapping("/me")
  public ApiResponse<Map<String,Object>> me(HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    JwtService.Claims c = (JwtService.Claims) req.getAttribute("claims");
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("userId", p.userId()); m.put("role", p.role());
    m.put("mustChangePassword", c != null && c.mcp); m.put("mustEnrollMfa", c != null && c.menr);
    return ApiResponse.ok(m); }

  private Totp.Base32Key randomKey() { byte[] b = new byte[20]; rnd.nextBytes(b); return new Totp.Base32Key(b); }
  private static String mask(String s) { return s == null || s.length() < 2 ? "**" : s.substring(0, 1) + "**"; }
  private static String ip(HttpServletRequest req) { String x = req.getHeader("X-Real-IP");
    return x != null ? x : req.getRemoteAddr(); }
}
