package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 导出双人复核工作流：申请 → 他人审批（禁止自批）→ 明文一次性原子下载；脱敏导出可直接下载但全程留痕与水印 */
@RestController
@RequestMapping("/api/b/registrations/export")
public class ExportController {
  private final JdbcTemplate db;
  private final CipherProvider crypto;
  private final UserStore users;
  private final AuditWriter audit;
  public ExportController(JdbcTemplate db, CipherProvider crypto, UserStore users, AuditWriter audit) {
    this.db = db; this.crypto = crypto; this.users = users; this.audit = audit; }

  @GetMapping("")
  public ApiResponse<Object> list(HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    List<Map<String,Object>> rs = db.queryForList("SELECT id, applicant_id, approver_id, activity_id, plaintext, reason, status, downloaded_at, created_at, watermark FROM sec_export_request ORDER BY id DESC LIMIT 100");
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rs) {
      Map<String,Object> m = new LinkedHashMap<>(r);
      m.put("applicantName", users.usernameOf(((Number) r.get("applicant_id")).longValue()));
      m.put("approverName", r.get("approver_id") == null ? null : users.usernameOf(((Number) r.get("approver_id")).longValue()));
      m.put("mine", ((Number) r.get("applicant_id")).longValue() == Long.parseLong(p.userId()));
      out.add(m);
    }
    return ApiResponse.ok(out); }

  @PostMapping("/apply")
  @Requires("reg:read")
  public ApiResponse<Object> apply(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
    if (reason.length() < 8) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "导出用途说明至少 8 个字");
    boolean plain = Boolean.parseBoolean(String.valueOf(body.get("plaintext")));
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    Long activityId = body.get("activityId") == null ? null : Long.valueOf(String.valueOf(body.get("activityId")));
    String wm = "AC-EXP-" + Long.toString(System.currentTimeMillis(), 36).toUpperCase();
    String st = plain ? "PENDING" : "APPROVED";
    List<Long> ids = db.queryForList("INSERT INTO sec_export_request(applicant_id, activity_id, plaintext, reason, status, approver_id, decided_at, watermark) VALUES (?,?,?,?,?, ?, ?, ?) RETURNING id",
        Long.class, Long.parseLong(p.userId()), activityId, plain ? 1 : 0, reason, st, plain ? null : Long.parseLong(p.userId()), plain ? null : java.sql.Timestamp.from(Instant.now()), wm);
    long id = ids.get(0);
    audit.write(Long.parseLong(p.userId()), p.role(), "export:apply", "export", String.valueOf(id), 0, req.getRemoteAddr(), null, "{\"plaintext\":" + plain + ",\"watermark\":\"" + wm + "\"}");
    return ApiResponse.ok(Map.of("exportId", id, "status", st, "watermark", wm, "note", plain ? "已提交审批，须由安全管理员(SEC_ADMIN)复核后一次性下载" : "脱敏导出已生成，可直接下载")); }

  @PostMapping("/{id}/approve")
  @Requires("reg:export:approve")
  public ApiResponse<Object> approve(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    List<Map<String,Object>> rows = db.queryForList("SELECT applicant_id, status, plaintext FROM sec_export_request WHERE id = ?", id);
    if (rows.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "导出申请不存在");
    Map<String,Object> r = rows.get(0);
    if (uid == ((Number) r.get("applicant_id")).longValue())
      return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "双人复核要求：申请人不得审批自己的申请");
    boolean ok = Boolean.parseBoolean(String.valueOf(body.getOrDefault("approve", true)));
    db.update("UPDATE sec_export_request SET status = ?, approver_id = ?, decided_at = now() WHERE id = ?", ok ? "APPROVED" : "REJECTED", uid, id);
    audit.write(uid, p.role(), "export:approve", "export", String.valueOf(id), 0, req.getRemoteAddr(), null, "{\"approve\":" + ok + "}");
    return ApiResponse.ok(Map.of("status", ok ? "APPROVED" : "REJECTED")); }

  @GetMapping("/{id}/download")
  public ResponseEntity<byte[]> download(@PathVariable long id, HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    List<Map<String,Object>> rows = db.queryForList("SELECT * FROM sec_export_request WHERE id = ?", id);
    if (rows.isEmpty()) return textResp(null, 404, "申请不存在");
    Map<String,Object> r = rows.get(0);
    if (uid != ((Number) r.get("applicant_id")).longValue()) return textResp(null, 403, "仅申请人本人可下载");
    boolean plain = ((Number) r.get("plaintext")).intValue() == 1;
    String status = String.valueOf(r.get("status"));
    if (plain && !"APPROVED".equals(status)) return textResp(null, 403, "明文导出尚未通过双人复核审批");
    if (plain) {
      // 原子单次下载：并发或重复下载仅第一次成功
      int updated = db.update("UPDATE sec_export_request SET downloaded_at = now() WHERE id = ? AND downloaded_at IS NULL AND status = 'APPROVED'", id);
      if (updated == 0) return textResp(null, 409, "一次性明文下载链接已使用，如需再次导出请重新申请审批");
    }
    Long activityId = r.get("activity_id") == null ? null : ((Number) r.get("activity_id")).longValue();
    String csv = buildCsv(activityId, plain, r);
    audit.write(uid, p.role(), plain ? "export:download:plain" : "export:download:masked", "export", String.valueOf(id), 0, req.getRemoteAddr(), null, "{\"watermark\":\"" + r.get("watermark") + "\",\"plaintext\":" + plain + "}");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"export_" + id + ".csv\"")
        .header("Cache-Control", "no-store")
        .body(csv.getBytes(StandardCharsets.UTF_8)); }

  private String buildCsv(Long activityId, boolean plain, Map<String,Object> reqRow) {
    String sql = "SELECT id, status, contact_phone_enc, contact_name_enc, created_at FROM reg_registration WHERE deleted = 0"
        + (activityId != null ? " AND activity_id = " + activityId : "") + " ORDER BY created_at DESC LIMIT 5000";
    List<Map<String,Object>> regs = db.queryForList(sql);
    Set<String> answerKeys = new TreeSet<>();
    Map<Long, Map<String,String>> ansByReg = new HashMap<>();
    for (Map<String,Object> rg : regs) {
      long rid = ((Number) rg.get("id")).longValue();
      Map<String,String> am = new TreeMap<>();
      for (Map<String,Object> a : db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ?", rid)) {
        String kind = (String) a.get("value_kind"), key = (String) a.get("field_key");
        if ("TEXT".equals(kind) && !plain && a.get("value_plain") != null) {
          String pv = (String) a.get("value_plain");
          am.put(key, pv); // 非敏感文本按原样
        } else {
          String pv = a.get("value_plain") != null ? (String) a.get("value_plain") : dec(a.get("value_enc"), "reg.answer");
          am.put(key, plain ? pv : maskByKind(kind, pv));
        }
        answerKeys.add(key);
      }
      ansByReg.put(rid, am);
    }
    StringBuilder sb = new StringBuilder("\uFEFF");
    String wm = "# 合规水印 导出单号=" + reqRow.get("id") + " 水印码=" + reqRow.get("watermark")
        + " 申请人=" + users.usernameOf(((Number) reqRow.get("applicant_id")).longValue())
        + " 审批人=" + (reqRow.get("approver_id") == null ? "-" : String.valueOf(reqRow.get("approver_id")))
        + " 模式=" + (plain ? "明文(已审批单次下载)" : "脱敏")
        + " 用途=" + String.valueOf(reqRow.get("reason")).replace("\n", " ")
        + " 生成时间=" + Instant.now();
    sb.append(wm).append("\n");
    sb.append("记录ID,报名状态,手机号,姓名");
    for (String k : answerKeys) sb.append(",").append(csvCell(k));
    sb.append("\n");
    for (Map<String,Object> rg : regs) {
      long rid = ((Number) rg.get("id")).longValue();
      String ph = dec(rg.get("contact_phone_enc"), "reg.phone"), nm = dec(rg.get("contact_name_enc"), "reg.name");
      sb.append(csvCell(String.valueOf(rid))).append(",").append(csvCell(String.valueOf(rg.get("status")))).append(",")
          .append(csvCell(plain ? ph : (ph == null ? "" : Masking.phone(ph)))).append(",")
          .append(csvCell(plain ? nm : (nm == null ? "" : Masking.name(nm))));
      Map<String,String> am = ansByReg.get(rid);
      for (String k : answerKeys) sb.append(",").append(csvCell(am.getOrDefault(k, "")));
      sb.append("\n");
    }
    sb.append(wm).append("\n");
    return sb.toString(); }

  private static String maskByKind(String kind, String v) {
    if (v == null) return "";
    return switch (kind) { case "PHONE" -> Masking.phone(v); case "IDCARD" -> Masking.idCard(v);
      default -> v.isEmpty() ? "" : v.charAt(0) + "**"; }; }
  private String dec(Object enc, String ctx) { return enc == null ? "" : new String(crypto.open(String.valueOf(enc), ctx), StandardCharsets.UTF_8); }
  private static String csvCell(String v) {
    if (v == null) return "\"\"";
    String s = v;
    if (s.matches("(?s)^[=+\\-@].*")) s = "'" + s;
    return "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""; }
  private static ResponseEntity<byte[]> textResp(HttpHeaders h, int code, String m) {
    return ResponseEntity.status(code).contentType(MediaType.TEXT_PLAIN).body(m.getBytes(StandardCharsets.UTF_8)); }
}
