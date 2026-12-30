
package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.domain.NoticeMailService;
import com.ac.security.AdminPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
  private final NoticeMailService mail;
  private final ObjectMapper mapper = new ObjectMapper();
  private final Map<Long, Map<String, Map<String,Object>>> schemaCache = new java.util.concurrent.ConcurrentHashMap<>();
  public RegistrationAdminController(JdbcTemplate db, CipherProvider crypto, AuditWriter audit, NoticeMailService mail) {
    this.db = db; this.crypto = crypto; this.audit = audit; this.mail = mail; }
  /** 审核结果邮件通知（报名审核通过/驳回）；用户未绑定邮箱或邮件通道未启用时静默跳过，绝不影响审核结果 */
  private NoticeMailService.SendOutcome sendReviewMail(long regId, boolean approve, String reason, HttpServletRequest req) {
    try {
      List<Map<String,Object>> rr = db.queryForList("SELECT r.user_id, r.contact_name_enc, r.activity_id, a.title, a.code FROM reg_registration r LEFT JOIN act_activity a ON a.id = r.activity_id WHERE r.id = ?", regId);
      if (rr.isEmpty() || rr.get(0).get("user_id") == null) return null;
      Map<String,Object> r = rr.get(0);
      long uid = ((Number) r.get("user_id")).longValue();
      String email = mail.userEmail(uid); if (email == null || email.isBlank()) return null;
      String base = NoticeRequestSupport.baseUrl(mail, req);
      Map<String,String> vars = mail.baseVars(base);
      vars.put("user_name", mail.userName(uid, mail.decryptContactName(r.get("contact_name_enc"))));
      vars.put("activity_title", r.get("title") == null ? "活动" : String.valueOf(r.get("title")));
      vars.put("result", approve ? "审核通过" : "已驳回");
      vars.put("reason", approve ? "报名信息审核通过，请按活动安排参加。" : (reason == null || reason.isBlank() ? "报名信息不符合要求，请修改后重新提交。" : reason));
      vars.put("time", mail.nowTime());
      vars.put("activity_url", base + "/#activity=" + (r.get("code") == null ? "" : r.get("code")));
      return mail.sendMail("REG_REVIEW", email, vars, "reg-review:" + regId + ":" + System.currentTimeMillis(), r.get("activity_id") == null ? null : ((Number) r.get("activity_id")).longValue(), false);
    } catch (Exception e) { return null; } }

  @GetMapping("")
  @Requires("reg:read")
  public ApiResponse<Object> list(@RequestParam(required = false) Long activityId,
      @RequestParam(defaultValue = "false") boolean includeDeleted, HttpServletRequest req) {
    String base = "SELECT r.id, r.activity_id, r.template_id, r.channel, r.status, r.contact_name_enc, r.contact_phone_enc, r.created_at, " +
        "a.title AS activity_title, a.status AS activity_status, COALESCE(a.deleted, 0) AS activity_deleted, COALESCE(a.form_template_id, r.template_id) AS schema_form_id " +
        "FROM reg_registration r LEFT JOIN act_activity a ON a.id = r.activity_id WHERE r.deleted = 0";
    List<Map<String,Object>> rows;
    if (activityId != null) rows = db.queryForList(base + " AND r.activity_id = ? ORDER BY r.created_at DESC LIMIT 100", activityId);
    else if (includeDeleted) rows = db.queryForList(base + " ORDER BY r.created_at DESC LIMIT 100");
    else rows = db.queryForList(base + " AND COALESCE(a.deleted, 1) = 0 ORDER BY r.created_at DESC LIMIT 100");
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", r.get("id")); m.put("status", r.get("status")); m.put("channel", r.get("channel")); m.put("createdAt", String.valueOf(r.get("created_at")));
      m.put("activityId", r.get("activity_id"));
      m.put("activityTitle", r.get("activity_title"));
      m.put("activityStatus", r.get("activity_status"));
      m.put("activityDeleted", r.get("activity_deleted") != null && ((Number) r.get("activity_deleted")).intValue() == 1);
      m.put("title", r.get("activity_title"));
      String phone = r.get("contact_phone_enc") == null ? null : new String(crypto.open((String) r.get("contact_phone_enc"), "reg.phone"), StandardCharsets.UTF_8);
      String name = r.get("contact_name_enc") == null ? null : new String(crypto.open((String) r.get("contact_name_enc"), "reg.name"), StandardCharsets.UTF_8);
      m.put("phone", phone == null ? null : Masking.phone(phone));
      m.put("name", name == null ? null : Masking.name(name));
      // 报名字段明细：非敏感字段（TEXT）直接展示明文；敏感字段（手机号/姓名/加密项）仅展示掩码，查看明文走受控 reveal 接口
      List<Map<String,Object>> answers = new ArrayList<>();
      Map<String, Map<String,Object>> meta = schemaMetaOf(r.get("schema_form_id"));
      for (Map<String,Object> a : db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ? ORDER BY id", r.get("id"))) {
        String key = String.valueOf(a.get("field_key"));
        String kind = a.get("value_kind") == null ? "TEXT" : String.valueOf(a.get("value_kind"));
        Map<String, Object> fm = meta.get(key);
        String label = fm == null ? key : String.valueOf(fm.getOrDefault("label", key));
        String type = fm == null ? "text" : String.valueOf(fm.getOrDefault("type", "text"));
        boolean nonSensitive = "TEXT".equals(kind) && a.get("value_plain") != null;
        String val;
        if (nonSensitive) val = String.valueOf(a.get("value_plain"));
        else {
          String pv = a.get("value_plain") != null ? String.valueOf(a.get("value_plain")) : decAnswer(a.get("value_enc"));
          val = maskAnswer(pv, kind, type);
        }
        if (val.length() > 2000) val = val.substring(0, 2000) + "…";
        Map<String,Object> am = new LinkedHashMap<>();
        am.put("key", key); am.put("label", label); am.put("type", type); am.put("kind", kind);
        am.put("sensitive", !nonSensitive); am.put("value", val);
        answers.add(am);
      }
      m.put("answers", answers);
      out.add(m);
    }
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reg:list", "reg", "list", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(out); }

  private String decAnswer(Object enc) {
    if (enc == null) return "";
    try { return new String(crypto.open((String) enc, "reg.answer"), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }

  private static String maskAnswer(String v, String kind, String type) {
    if (v == null || v.isEmpty()) return "";
    if ("image".equals(type) || "video".equals(type) || "file".equals(type)) {
      long n = java.util.Arrays.stream(v.split(",")).filter(x -> x != null && !x.isBlank()).count();
      return "已上传 " + n + " 个文件";
    }
    if ("PHONE".equals(kind) || "phone".equals(type)) { String m = Masking.phone(v); return m == null ? "***" : m; }
    if ("IDCARD".equals(kind) || "idcard".equals(type)) { String m = Masking.idCard(v); return m == null ? "***" : m; }
    if (v.length() <= 1) return "*";
    if (v.length() <= 4) return v.substring(0, 1) + "***";
    return v.substring(0, 1) + "***" + v.substring(v.length() - 1);
  }

  private Map<String, Map<String,Object>> schemaMetaOf(Object formId) {
    if (formId == null) return Collections.emptyMap();
    long fid;
    try { fid = ((Number) formId).longValue(); } catch (Exception e) { return Collections.emptyMap(); }
    return schemaCache.computeIfAbsent(fid, k -> {
      Map<String, Map<String,Object>> out = new LinkedHashMap<>();
      try {
        String sch = db.queryForObject("SELECT schema::text FROM form_lib WHERE id = ?", String.class, fid);
        JsonNode fs = mapper.readTree(sch).get("fields");
        if (fs != null && fs.isArray()) for (JsonNode f : fs) {
          Map<String,Object> fm = new LinkedHashMap<>();
          fm.put("label", f.has("label") ? f.get("label").asText() : f.path("key").asText());
          fm.put("type", f.has("type") ? f.get("type").asText() : "text");
          out.put(f.path("key").asText(), fm);
        }
      } catch (Exception ignored) {}
      return out;
    }); }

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
    int updated = 0, emailed = 0;
    for (Long id : ids) {
      int n = db.update("UPDATE reg_registration SET status = ?, reject_reason = ?, updated_at = now() WHERE id = ? AND status = 'PENDING'",
          approve ? "APPROVED" : "REJECTED", approve ? null : reason, id);
      if (n > 0) {
        updated += n; audit.write(uid, p.role(), "reg:review", "reg", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
        NoticeMailService.SendOutcome eo = sendReviewMail(id, approve, reason, req);
        if (eo != null && eo.ok) emailed++;
      }
    }
    Map<String,Object> res = new LinkedHashMap<>();
    res.put("updated", updated); res.put("selected", ids.size()); res.put("status", approve ? "APPROVED" : "REJECTED"); res.put("emailed", emailed);
    return ApiResponse.ok(res);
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
    NoticeMailService.SendOutcome eo = n > 0 ? sendReviewMail(id, approve, reason, req) : null;
    return ApiResponse.ok(Map.of("updated", n, "status", approve ? "APPROVED" : "REJECTED", "emailed", eo != null && eo.ok)); }
}

