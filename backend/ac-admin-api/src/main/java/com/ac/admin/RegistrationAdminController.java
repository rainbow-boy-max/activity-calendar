
package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/b/registrations")
public class RegistrationAdminController {
  private final JdbcTemplate db;
  private final CipherProvider crypto;
  private final AuditWriter audit;
  public RegistrationAdminController(JdbcTemplate db, CipherProvider crypto, AuditWriter audit) {
    this.db = db; this.crypto = crypto; this.audit = audit; }
  @GetMapping("")
  @Requires("reg:read")
  public ApiResponse<Object> list(@RequestParam(required = false) Long activityId, HttpServletRequest req) {
    List<Map<String,Object>> rows = activityId == null
      ? db.queryForList("SELECT id, activity_id, channel, status, contact_name_enc, contact_phone_enc, created_at FROM reg_registration WHERE deleted = 0 ORDER BY created_at DESC LIMIT 50")
      : db.queryForList("SELECT id, activity_id, channel, status, contact_name_enc, contact_phone_enc, created_at FROM reg_registration WHERE activity_id = ? AND deleted = 0 ORDER BY created_at DESC LIMIT 50", activityId);
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", r.get("id")); m.put("status", r.get("status")); m.put("channel", r.get("channel")); m.put("createdAt", String.valueOf(r.get("created_at")));
      String phone = r.get("contact_phone_enc") == null ? null : new String(crypto.open((String) r.get("contact_phone_enc"), "reg.phone"), StandardCharsets.UTF_8);
      String name = r.get("contact_name_enc") == null ? null : new String(crypto.open((String) r.get("contact_name_enc"), "reg.name"), StandardCharsets.UTF_8);
      m.put("phone", phone == null ? null : Masking.phone(phone));
      m.put("name", name == null ? null : Masking.name(name));
      out.add(m); }
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reg:list", "reg", "list", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(out); }
  @PostMapping("/review-batch")
  @Requires("reg:review")
  public ApiResponse<Object> reviewBatch(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    boolean approve = Boolean.parseBoolean(String.valueOf(body.get("approve")));
    String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
    if (!approve && reason.isEmpty()) reason = "报名信息不符合要求，请修改后重新提交";
    List<Long> ids = new ArrayList<>();
    Object raw = body.get("ids");
    if (raw instanceof List<?> l) for (Object x : l) { try { ids.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignored) {} }
    if (ids.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先勾选要审核的报名记录");
    if (ids.size() > 200) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "一次最多批量审核 200 条");
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    int updated = 0;
    for (Long id : ids) {
      int n = db.update("UPDATE reg_registration SET status = ?, reject_reason = ?, updated_at = now() WHERE id = ? AND status = 'PENDING'",
          approve ? "APPROVED" : "REJECTED", approve ? null : reason, id);
      if (n > 0) { updated += n; audit.write(uid, p.role(), "reg:review", "reg", String.valueOf(id), 0, req.getRemoteAddr(), null, null); }
    }
    return ApiResponse.ok(Map.of("updated", updated, "selected", ids.size(), "status", approve ? "APPROVED" : "REJECTED"));
  }

  @PostMapping("/{id}/review")
  @Requires("reg:review")
  public ApiResponse<Object> review(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    boolean approve = Boolean.parseBoolean(String.valueOf(body.get("approve")));
    String reason = body.get("reason") == null ? null : String.valueOf(body.get("reason"));
    int n = db.update("UPDATE reg_registration SET status = ?, reject_reason = ?, updated_at = now() WHERE id = ? AND status = 'PENDING'",
        approve ? "APPROVED" : "REJECTED", approve ? null : reason, id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reg:review", "reg", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("updated", n, "status", approve ? "APPROVED" : "REJECTED")); }
}

