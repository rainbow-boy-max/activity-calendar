package com.ac.admin;
import com.ac.security.*;
import com.ac.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import java.util.Set;

/** 后台统一入口：双因子签发的 JWT + 写操作 X-AC-Admin 头 + Origin 校验 + 版本/吊销检查 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {
  public static final String WRITE_HEADER = "X-AC-Admin";
  private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");
  /** mcp/menr（初始化未完成）时仅放行的路径 */
  private static final Set<String> INIT_PATHS = Set.of("/api/b/auth/me", "/api/b/auth/password", "/api/b/auth/logout", "/api/b/auth/mfa/enroll", "/api/b/auth/mfa/activate");
  private final JwtService jwt;
  private final TokenRegistry registry;
  private final UserStore users;
  private final String allowedOrigin;
  public AdminAuthInterceptor(JwtService jwt, TokenRegistry registry, UserStore users,
                              @Value("${ac.admin.allowed-origin:https://activity.example.com}") String allowedOrigin) {
    this.jwt = jwt; this.registry = registry; this.users = users; this.allowedOrigin = allowedOrigin; }
  @Override
  public boolean preHandle(@NonNull HttpServletRequest req, @NonNull HttpServletResponse res, @NonNull Object handler) {
    String path = req.getRequestURI();
    if (Set.of("/api/b/auth/login", "/api/b/auth/mfa", "/api/b/auth/bootstrap").contains(path)) return true;
    String auth = req.getHeader("Authorization");
    if (auth == null || !auth.startsWith("Bearer ")) return fail(res, 401, ErrorCode.UNAUTHORIZED);
    try {
      JwtService.Claims c = jwt.parse(auth.substring(7), "b");
      if (registry.revoked(c.jti)) return fail(res, 401, ErrorCode.UNAUTHORIZED);
      if (c.tv != registry.tokenVersion(c.sub)) return fail(res, 401, ErrorCode.UNAUTHORIZED);
      if ((c.mcp || c.menr) && !INIT_PATHS.contains(path)) return fail(res, 403, ErrorCode.INIT_REQUIRED);
      if (WRITE_METHODS.contains(req.getMethod())) {
        if (!"1".equals(req.getHeader(WRITE_HEADER))) return fail(res, 403, ErrorCode.FORBIDDEN);
        String origin = req.getHeader("Origin");
        if (origin != null && !origin.isBlank() && !allowedOrigin.equals(origin)) return fail(res, 403, ErrorCode.FORBIDDEN); }
      String liveRole;
      try { liveRole = String.join(",", users.rolesOf(Long.parseLong(c.sub))); }
      catch (Exception ex) { liveRole = ""; }
      if (liveRole.isEmpty()) liveRole = c.role;
      req.setAttribute("principal", new AdminPrincipal(c.sub, c.sub, liveRole, c.tv));
      req.setAttribute("claims", c);
      if (handler instanceof HandlerMethod hm && hm.hasMethodAnnotation(Requires.class)) {
        Requires r = hm.getMethodAnnotation(Requires.class);
        AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
        try { new AccessPolicy().require(p.role(), r.value()); }
        catch (ForbiddenException fe) { return fail(res, 403, ErrorCode.FORBIDDEN); } }
      return true;
    } catch (JwtException e) { return fail(res, 401, ErrorCode.UNAUTHORIZED); } }
  private static boolean fail(HttpServletResponse res, int status, ErrorCode code) {
    try {
      res.setStatus(status);
      res.setContentType("application/json;charset=UTF-8");
      res.getWriter().write("{\"code\":" + code.code + ",\"message\":\"" + code.message
          + "\",\"data\":null,\"traceId\":null}");
    } catch (Exception ignored) { }
    return false; }
}
