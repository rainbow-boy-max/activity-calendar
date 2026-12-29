package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 受控明文查看：@Requires("reg:reveal") + 登录口令二次验证 + 用途必填(≥8字) + 审计（审计不含明文值） */
@RestController
public class RevealController {
  private final JdbcTemplate db;
  private final CipherProvider crypto;
  private final UserStore users;
  private final AuditWriter audit;
  private final ObjectMapper mapper = new ObjectMapper();
  public RevealController(JdbcTemplate db, CipherProvider crypto, UserStore users, AuditWriter audit) {
    this.db = db; this.crypto = crypto; this.users = users; this.audit = audit; }
  @GetMapping("/api/b/registrations/{id}/reveal")
  @Requires("reg:reveal")
  @AllowPlain
  public ApiResponse<Object> reveal(@PathVariable long id,
      @RequestParam(defaultValue = "phone") String fieldKeys,
      @RequestParam String password,
      @RequestParam String reason,
      HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    if (reason == null || reason.trim().length() < 8)
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "用途说明至少 8 个字（写入审计留痕）");
    if (!users.verifyPassword(uid, password))
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "二次身份验证失败");
    List<Map<String,Object>> rs = db.queryForList("SELECT r.contact_phone_enc, r.contact_name_enc, COALESCE(a.form_template_id, r.template_id) AS form_id FROM reg_registration r LEFT JOIN act_activity a ON a.id = r.activity_id WHERE r.id = ?", id);
    if (rs.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "记录不存在");
    Map<String,Object> row = rs.get(0), out = new LinkedHashMap<>();
    boolean revealAll = fieldKeys == null || fieldKeys.isBlank() || fieldKeys.contains("all");
    if (revealAll) {
      out.put("phone", dec(row.get("contact_phone_enc"), "reg.phone"));
      out.put("name", dec(row.get("contact_name_enc"), "reg.name"));
      Map<String, Map<String,String>> meta = new LinkedHashMap<>();
      try {
        if (row.get("form_id") != null) {
          String sch = db.queryForObject("SELECT schema::text FROM form_lib WHERE id = ?", String.class, ((Number) row.get("form_id")).longValue());
          JsonNode fs = mapper.readTree(sch).get("fields");
          if (fs != null && fs.isArray()) for (JsonNode f : fs) {
            Map<String,String> fm = new LinkedHashMap<>();
            fm.put("label", f.has("label") ? f.get("label").asText() : f.path("key").asText());
            fm.put("type", f.has("type") ? f.get("type").asText() : "text");
            meta.put(f.path("key").asText(), fm);
          }
        }
      } catch (Exception ignored) {}
      List<Map<String,Object>> ansOut = new ArrayList<>();
      for (Map<String,Object> a : db.queryForList("SELECT field_key, value_plain, value_enc FROM reg_answer WHERE registration_id = ? ORDER BY id", id)) {
        String key = String.valueOf(a.get("field_key"));
        String val = a.get("value_plain") != null ? String.valueOf(a.get("value_plain")) : dec(a.get("value_enc"), "reg.answer");
        Map<String,String> fm = meta.get(key);
        Map<String,Object> am = new LinkedHashMap<>();
        am.put("key", key); am.put("label", fm == null ? key : fm.get("label")); am.put("type", fm == null ? "text" : fm.get("type")); am.put("value", val == null ? "" : val);
        ansOut.add(am);
      }
      out.put("answers", ansOut);
    } else {
      for (String key : fieldKeys.split(",")) {
        String k = key.trim();
        if (k.equals("phone")) out.put("phone", dec(row.get("contact_phone_enc"), "reg.phone"));
        else if (k.equals("name")) out.put("name", dec(row.get("contact_name_enc"), "reg.name"));
      }
    }
    audit.write(uid, p.role(), "reg:reveal", "reg", String.valueOf(id), 0, req.getRemoteAddr(), null, "{\"reason\":\"" + reason.replace("\"","'") + "\"}");
    return ApiResponse.ok(out); }
  private String dec(Object enc, String ctx) {
    return enc == null ? null : new String(crypto.open((String) enc, ctx), StandardCharsets.UTF_8); }
}
