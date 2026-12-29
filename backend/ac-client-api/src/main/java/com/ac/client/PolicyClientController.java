package com.ac.client;
import com.ac.common.ApiResponse;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/policies")
public class PolicyClientController {
  private final JdbcTemplate db;
  public PolicyClientController(JdbcTemplate db) { this.db = db; }
  @GetMapping("")
  public ApiResponse<Object> list() {
    List<Map<String,Object>> rows = db.queryForList("SELECT policy_key AS key, title, content_html, version, updated_at FROM sys_policy_doc ORDER BY CASE policy_key WHEN 'USER_AGREEMENT' THEN 1 WHEN 'PRIVACY_POLICY' THEN 2 ELSE 3 END");
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("key", r.get("key")); m.put("title", r.get("title")); m.put("contentHtml", r.get("content_html")); m.put("version", r.get("version")); m.put("updatedAt", String.valueOf(r.get("updated_at")));
      out.add(m); }
    return ApiResponse.ok(out); }
}
