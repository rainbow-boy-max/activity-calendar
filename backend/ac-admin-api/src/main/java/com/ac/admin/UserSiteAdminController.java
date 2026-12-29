package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 站点管理、C 端注册用户管理与用户注册附加表单设计 */
@RestController
@RequestMapping("/api/b")
public class UserSiteAdminController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final AuditWriter audit;
  private final ObjectMapper mapper = new ObjectMapper();
  public UserSiteAdminController(JdbcTemplate db, CipherProvider cipher, AuditWriter audit) { this.db = db; this.cipher = cipher; this.audit = audit; }

  private long uid(HttpServletRequest req) { AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal"); return Long.parseLong(p.userId()); }
  private String role(HttpServletRequest req) { return ((AdminPrincipal) req.getAttribute("principal")).role(); }
  private static String maskEmail(String e) { int at = e.indexOf('@'); return at <= 1 ? "***" + (at > 0 ? e.substring(at) : "") : e.charAt(0) + "***" + e.substring(at); }

  @GetMapping("/sites")
  @Requires("activity:read")
  public ApiResponse<Object> sites() {
    List<Map<String,Object>> rows = db.queryForList("SELECT id, name, site_url, guide_text, sort, status FROM site_def ORDER BY sort, id");
    for (Map<String,Object> r : rows) {
      long id = ((Number) r.get("id")).longValue();
      r.put("boundUsers", db.queryForObject("SELECT count(*) FROM c_user_site WHERE site_id = ?", Long.class, id));
      r.put("boundActs", db.queryForObject("SELECT count(*) FROM act_site_bind WHERE site_id = ?", Long.class, id)); }
    return ApiResponse.ok(rows); }

  @PostMapping("/sites")
  @Requires("activity:update")
  public ApiResponse<Object> createSite(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
    if (name.isEmpty() || name.length() > 64) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点名称需为 1-64 字");
    Integer c = db.queryForObject("SELECT count(*) FROM site_def WHERE name = ?", Integer.class, name);
    if (c != null && c > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点名称已存在");
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    Integer mx = db.queryForObject("SELECT COALESCE(MAX(sort),0) FROM site_def", Integer.class);
    db.update("INSERT INTO site_def(id, name, site_url, guide_text, sort, status) VALUES (?,?,?,?,?,1)", id, name,
        str(body.get("siteUrl")), str(body.get("guideText")), mx == null ? 1 : mx + 1);
    audit.write(uid(req), role(req), "site:create", "site", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return sites(); }

  @PutMapping("/sites/{id}")
  @Requires("activity:update")
  public ApiResponse<Object> updateSite(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    List<Map<String,Object>> cur = db.queryForList("SELECT name, site_url, guide_text, sort, status FROM site_def WHERE id = ?", id);
    if (cur.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "站点不存在");
    Map<String,Object> c = cur.get(0);
    String name = body.get("name") == null ? String.valueOf(c.get("name")) : String.valueOf(body.get("name")).trim();
    if (name.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点名称不能为空");
    Integer dup = db.queryForObject("SELECT count(*) FROM site_def WHERE name = ? AND id <> ?", Integer.class, name, id);
    if (dup != null && dup > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点名称已存在");
    int status = body.get("status") == null ? ((Number) c.get("status")).intValue() : Integer.parseInt(String.valueOf(body.get("status")));
    db.update("UPDATE site_def SET name=?, site_url=?, guide_text=?, sort=?, status=? WHERE id=?",
        name, body.containsKey("siteUrl") ? str(body.get("siteUrl")) : c.get("site_url"),
        body.containsKey("guideText") ? str(body.get("guideText")) : c.get("guide_text"),
        body.get("sort") == null ? c.get("sort") : Integer.parseInt(String.valueOf(body.get("sort"))), status, id);
    audit.write(uid(req), role(req), "site:update", "site", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return sites(); }

  @DeleteMapping("/sites/{id}")
  @Requires("activity:update")
  public ApiResponse<Object> deleteSite(@PathVariable long id, HttpServletRequest req) {
    Long uc = db.queryForObject("SELECT count(*) FROM c_user_site WHERE site_id = ?", Long.class, id);
    Long ac = db.queryForObject("SELECT count(*) FROM act_site_bind WHERE site_id = ?", Long.class, id);
    if ((uc != null && uc > 0) || (ac != null && ac > 0))
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该站点已被 " + (uc == null ? 0 : uc) + " 个用户和 " + (ac == null ? 0 : ac) + " 个活动关联，无法删除（可改为停用）");
    db.update("DELETE FROM site_def WHERE id = ?", id);
    audit.write(uid(req), role(req), "site:delete", "site", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return sites(); }

  @GetMapping("/user-reg-form")
  @Requires("activity:read")
  public ApiResponse<Object> regForm() {
    List<Map<String,Object>> r = db.queryForList("SELECT version, schema::text AS schema FROM user_reg_form WHERE id = 1");
    if (r.isEmpty()) return ApiResponse.ok(Map.of("version", 1, "schema", "{\"fields\":[]}"));
    return ApiResponse.ok(r.get(0)); }

  @PutMapping("/user-reg-form")
  @Requires("form:write")
  public ApiResponse<Object> saveRegForm(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String schema = str(body.get("schema"));
    if (schema == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "schema 必填");
    try {
      JsonNode fields = mapper.readTree(schema).get("fields");
      if (fields != null && fields.isArray()) for (JsonNode f : fields) {
        String k = f.path("key").asText("");
        if (Set.of("phone", "email", "password", "sites").contains(k))
          return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "字段标识 " + k + " 为系统内置项，请换一个 key"); }
    } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "schema 格式错误"); }
    com.ac.domain.FormSchemaValidator v = new com.ac.domain.FormSchemaValidator();
    List<String> errs = v.validate(schema);
    if (!errs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, String.join("; ", errs));
    db.update("UPDATE user_reg_form SET schema = ?::jsonb, version = version + 1, updated_at = now() WHERE id = 1", schema);
    audit.write(uid(req), role(req), "user_reg_form:update", "config", "user_reg_form", 0, req.getRemoteAddr(), null, null);
    return regForm(); }

  @GetMapping("/cusers")
  @Requires("activity:read")
  public ApiResponse<Object> users() {
    List<Map<String,Object>> rows = db.queryForList("SELECT id, phone_enc, email_enc, extra_enc, status, created_at FROM c_user ORDER BY created_at DESC LIMIT 300");
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      long id = ((Number) r.get("id")).longValue();
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", String.valueOf(id));
      m.put("phone", r.get("phone_enc") == null ? "" : Masking.phone(new String(cipher.open((String) r.get("phone_enc"), "user.phone"), StandardCharsets.UTF_8)));
      m.put("email", r.get("email_enc") == null ? "" : maskEmail(new String(cipher.open((String) r.get("email_enc"), "user.email"), StandardCharsets.UTF_8)));
      m.put("status", r.get("status"));
      m.put("createdAt", String.valueOf(r.get("created_at")));
      Map<String,Object> extra = new LinkedHashMap<>();
      try { if (r.get("extra_enc") != null) extra = mapper.readValue(new String(cipher.open((String) r.get("extra_enc"), "user.extra"), StandardCharsets.UTF_8), Map.class); } catch (Exception ignored) {}
      m.put("extra", extra);
      List<Map<String,Object>> bs = db.queryForList("SELECT s.id AS site_id, s.name AS site_name, b.external_uid FROM c_user_site b JOIN site_def s ON s.id = b.site_id WHERE b.user_id = ? ORDER BY s.sort", id);
      m.put("sites", bs);
      out.add(m); }
    return ApiResponse.ok(out); }

  @PostMapping("/cusers/{id}/status")
  @Requires("activity:update")
  public ApiResponse<Object> userStatus(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    int st = body.get("status") != null && Integer.parseInt(String.valueOf(body.get("status"))) == 1 ? 1 : 0;
    db.update("UPDATE c_user SET status = ?, updated_at = now() WHERE id = ?", st, id);
    audit.write(uid(req), role(req), "cuser:status", "c_user", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("status", st)); }

  private static String str(Object v) { return v == null ? null : String.valueOf(v); }
}
