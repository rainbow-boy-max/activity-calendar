package com.ac.admin;
import com.ac.common.ApiResponse;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 业务操作审计视图：从防篡改审计表 sec_audit_log 只读查询业务操作记录（权限 activity:read）。
 *  安全/权限类底层审计（audit:read / 角色/密钥/登录等）按等保三权分立仍仅归 SEC_ADMIN / AUD_ADMIN 查看。 */
@RestController
@RequestMapping("/api/b/audit")
public class AuditLogController {
  private final JdbcTemplate db;
  public AuditLogController(JdbcTemplate db) { this.db = db; }

  @GetMapping("/ops")
  @Requires("activity:read")
  public ApiResponse<Object> ops(@RequestParam(required = false) String q,
                                 @RequestParam(defaultValue = "300") int limit) {
    int n = Math.min(Math.max(limit, 1), 500);
    String like = (q == null || q.isBlank()) ? null : "%" + q.trim() + "%";
    List<Map<String,Object>> rows = db.queryForList(
      "SELECT ts, actor_role, action, target_type, target_id, result, ip FROM sec_audit_log " +
      "WHERE action NOT IN ('audit:read','reg:list') " +
      "AND (?::text IS NULL OR action ILIKE ? OR target_type ILIKE ? OR target_id ILIKE ? OR actor_role ILIKE ?) " +
      "ORDER BY id DESC LIMIT ?", like, like, like, like, like, n);
    return ApiResponse.ok(rows); }
}
