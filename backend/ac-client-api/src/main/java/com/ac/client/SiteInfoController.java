package com.ac.client;
import com.ac.common.ApiResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 网站公开信息：C 端与管理端登录页/侧边栏/海报统一读取（可在管理后台「网站信息」修改） */
@RestController
@RequestMapping("/api/c/site-info")
public class SiteInfoController {
  private final JdbcTemplate db;
  public SiteInfoController(JdbcTemplate db) { this.db = db; }

  @GetMapping("")
  public ApiResponse<Object> get() { return ApiResponse.ok(load(db)); }

  public static Map<String,Object> load(JdbcTemplate db) {
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("siteName", "活动中心");
    m.put("logoUrl", "");
    m.put("tagline", "发现值得参与的活动");
    m.put("footerText", "");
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
    return m;
  }
}
