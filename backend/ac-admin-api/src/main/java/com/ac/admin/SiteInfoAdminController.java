package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 网站信息管理：名称 / Logo / 标语 / 页脚文案（更新需 config:write 权限并写审计） */
@RestController
@RequestMapping("/api/b/site-info")
public class SiteInfoAdminController {
  private final JdbcTemplate db;
  private final AuditWriter audit;
  public SiteInfoAdminController(JdbcTemplate db, AuditWriter audit) { this.db = db; this.audit = audit; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<Object> get() { return ApiResponse.ok(load()); }
  private Map<String,Object> load() {
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("siteName", "活动中心"); m.put("logoUrl", ""); m.put("tagline", "发现值得参与的活动"); m.put("footerText", "");
    try {
      List<Map<String,Object>> rows = db.queryForList("SELECT site_name, logo_url, tagline, footer_text FROM sys_site_info WHERE id = 1");
      if (!rows.isEmpty()) {
        Map<String,Object> r = rows.get(0);
        Object sn = r.get("site_name"), lu = r.get("logo_url"), tg = r.get("tagline"), ft = r.get("footer_text");
        if (sn != null && !String.valueOf(sn).isBlank()) m.put("siteName", String.valueOf(sn));
        m.put("logoUrl", lu == null ? "" : String.valueOf(lu));
        if (tg != null) m.put("tagline", String.valueOf(tg));
        m.put("footerText", ft == null ? "" : String.valueOf(ft));
      }
    } catch (Exception ignored) {}
    return m; }

  @PutMapping("")
  @Requires("config:write")
  public ApiResponse<Object> save(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String name = body.get("siteName") == null ? "" : String.valueOf(body.get("siteName")).trim();
    if (name.isEmpty() || name.length() > 32) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "网站名称需为 1-32 个字");
    String logo = body.get("logoUrl") == null ? "" : String.valueOf(body.get("logoUrl")).trim();
    if (!logo.isEmpty() && logo.length() > 512) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "Logo 地址过长（≤512）");
    if (!logo.isEmpty() && !logo.startsWith("/api/c/media/item/") && !logo.matches("(?i)^https://[^\\s\"'<>]+$"))
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "Logo 需上传图片，或填写 https:// 开头的图片直链");
    String tagline = body.get("tagline") == null ? "" : String.valueOf(body.get("tagline")).trim();
    if (tagline.length() > 80) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "标语最多 80 个字");
    String footer = body.get("footerText") == null ? "" : String.valueOf(body.get("footerText")).trim();
    if (footer.length() > 160) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "页脚文案最多 160 个字");
    db.update("INSERT INTO sys_site_info(id, site_name, logo_url, tagline, footer_text, updated_at) VALUES (1,?,?,?,?,now()) " +
        "ON CONFLICT (id) DO UPDATE SET site_name=EXCLUDED.site_name, logo_url=EXCLUDED.logo_url, tagline=EXCLUDED.tagline, footer_text=EXCLUDED.footer_text, updated_at=now()",
        name, logo, tagline, footer);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "site-info:update", "config", "sys_site_info", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(load());
  }
}
