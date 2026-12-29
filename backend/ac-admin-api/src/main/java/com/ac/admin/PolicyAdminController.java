package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.HtmlSanitizer;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 后台协议与政策文档管理（用户协议、隐私政策、报名注意事项，保存即升版本并写防篡改审计） */
@RestController
@RequestMapping("/api/b/policies")
public class PolicyAdminController {
  private static final Set<String> KEYS = Set.of("USER_AGREEMENT", "PRIVACY_POLICY", "REG_NOTICE");
  private final JdbcTemplate db; private final AuditWriter audit;
  public PolicyAdminController(JdbcTemplate db, AuditWriter audit) { this.db = db; this.audit = audit; }
  @GetMapping("") @Requires("config:write")
  public ApiResponse<Object> list() {
    return ApiResponse.ok(db.queryForList("SELECT policy_key, title, content_html, version, updated_at FROM sys_policy_doc ORDER BY CASE policy_key WHEN 'USER_AGREEMENT' THEN 1 WHEN 'PRIVACY_POLICY' THEN 2 ELSE 3 END")); }
  @PutMapping("/{key}") @Requires("config:write")
  public ApiResponse<Object> update(@PathVariable String key, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (!KEYS.contains(key)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "协议类型仅支持 USER_AGREEMENT / PRIVACY_POLICY / REG_NOTICE");
    String title = body.get("title") == null ? "" : String.valueOf(body.get("title")).trim();
    String html = body.get("contentHtml") == null ? "" : String.valueOf(body.get("contentHtml"));
    if (title.isEmpty() || title.length() > 120) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "协议标题不能为空且不超过 120 字");
    String clean = HtmlSanitizer.clean(html);
    if (clean.replaceAll("<[^>]+>", "").trim().isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "协议正文不能为空");
    db.update("UPDATE sys_policy_doc SET title=?, content_html=?, version=version+1, updated_at=now() WHERE policy_key=?", title, clean, key);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "policy:update", "policy", key, 0, req.getHeader("X-Real-IP") != null ? req.getHeader("X-Real-IP") : req.getRemoteAddr(), null, null);
    List<Map<String,Object>> r = db.queryForList("SELECT policy_key, title, content_html, version, updated_at FROM sys_policy_doc WHERE policy_key=?", key);
    return ApiResponse.ok(r.get(0)); }
}
