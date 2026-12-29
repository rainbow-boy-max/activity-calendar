package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.FormSchemaValidator;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 表单库：一份表单可被多个活动绑定；活动通过 form_template_id 单值引用保证同一时刻只绑 1 个表单 */
@RestController
@RequestMapping("/api/b/form-lib")
public class FormLibController {
  private final FormLibStore store;
  private final AuditWriter audit;
  private final JdbcTemplate db;
  private final FormSchemaValidator validator = new FormSchemaValidator();
  public FormLibController(FormLibStore store, AuditWriter audit, JdbcTemplate db) { this.store = store; this.audit = audit; this.db = db; }

  /** 校验并返回表单分类 ID（null 表示未分类）；非法时抛 IllegalArgumentException */
  private Long checkFormCategory(Object raw) {
    if (raw == null || String.valueOf(raw).isBlank() || "null".equals(String.valueOf(raw))) return null;
    long cid;
    try { cid = Long.parseLong(String.valueOf(raw)); } catch (Exception e) { throw new IllegalArgumentException("表单分类不合法"); }
    Long cnt = db.queryForObject("SELECT count(*) FROM act_category WHERE id = ? AND COALESCE(scope,'ACTIVITY') = 'FORM'", Long.class, cid);
    if (cnt == null || cnt == 0) throw new IllegalArgumentException("所选表单分类不存在");
    return cid; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<List<Map<String,Object>>> list(@RequestParam(required = false) String kind) { return ApiResponse.ok(store.list(kind)); }

  @GetMapping("/{id}")
  @Requires("activity:read")
  public ApiResponse<Map<String,Object>> get(@PathVariable long id) {
    Map<String,Object> f = store.byId(id);
    return f == null ? ApiResponse.fail(ErrorCode.NOT_FOUND.code, "表单不存在") : ApiResponse.ok(f); }

  @PostMapping("")
  @Requires("form:write")
  public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String name = str(body.get("name")), schema = str(body.get("schema"));
    if (name == null || name.isBlank()) name = "未命名报名表单";
    name = name.trim().substring(0, Math.min(128, name.trim().length()));
    if (schema == null || schema.isBlank()) schema = defaultSchema();
    List<String> errs = validator.validate(schema);
    if (!errs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "Schema 校验失败: " + String.join("; ", errs));
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    String kind = str(body.get("kind"));
    Long catId;
    try { catId = checkFormCategory(body.get("categoryId")); } catch (IllegalArgumentException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    long id = store.create(name, schema, Long.parseLong(p.userId()), "VOUCHER".equals(kind) ? "VOUCHER" : "REGISTER", catId);
    audit.write(Long.parseLong(p.userId()), p.role(), "form_lib:create", "form_lib", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  @PutMapping("/{id}")
  @Requires("form:write")
  public ApiResponse<Map<String,Object>> update(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    Map<String,Object> cur = store.byId(id);
    if (cur == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "表单不存在");
    String name = str(body.get("name")), schema = str(body.get("schema"));
    if (name != null && !name.isBlank()) name = name.trim().substring(0, Math.min(128, name.trim().length())); else name = null;
    // 部分更新：未传 schema 时沿用现有 schema（仅改名称/分类）
    boolean schemaProvided = body.containsKey("schema") && schema != null;
    if (schemaProvided) {
      List<String> errs = validator.validate(schema);
      if (!errs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "Schema 校验失败: " + String.join("; ", errs)); }
    else schema = String.valueOf(cur.get("schema"));
    Long catId;
    if (body.containsKey("categoryId")) {
      try { catId = checkFormCategory(body.get("categoryId")); } catch (IllegalArgumentException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    } else {
      Object oldCat = cur.get("category_id");
      catId = oldCat == null ? null : ((Number) oldCat).longValue(); }
    store.update(id, name, schema, catId);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "form_lib:update", "form_lib", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  @DeleteMapping("/{id}")
  @Requires("form:write")
  public ApiResponse<Object> delete(@PathVariable long id, HttpServletRequest req) {
    if (store.byId(id) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "表单不存在");
    long used = store.usedCount(id);
    if (used > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该表单正被 " + used + " 个活动绑定使用，请先解绑后再删除");
    store.delete(id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "form_lib:delete", "form_lib", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("deleted", true)); }

  static String defaultVoucherSchema() {
    return "{\"fields\":[{\"key\":\"v_desc\",\"label\":\"凭证文字说明\",\"type\":\"textarea\",\"sensitiveLevel\":\"GENERAL\",\"required\":true},{\"key\":\"v_image\",\"label\":\"凭证图片\",\"type\":\"image\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":false},{\"key\":\"v_video\",\"label\":\"凭证视频\",\"type\":\"video\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":false}]}";
  }
  static String defaultSchema() {
    return "{\"fields\":[{\"key\":\"name\",\"label\":\"真实姓名\",\"type\":\"text\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":true},{\"key\":\"phone\",\"label\":\"联系手机号\",\"type\":\"phone\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":true}]}"; }
  private static String str(Object v) { return v == null ? null : String.valueOf(v); }
  private static String ip(HttpServletRequest req) { String x = req.getHeader("X-Real-IP"); return x != null ? x : req.getRemoteAddr(); }
}