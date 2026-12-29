package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.HtmlSanitizer;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 报名专属富文文档库（含三级文档分类）：1 文档多活动共享，单活动最多 5 个 */
@RestController
@RequestMapping("/api/b/doc-lib")
public class DocLibController {
  private final JdbcTemplate db;
  private final AuditWriter audit;
  private final ActivityExtraStore extra;
  public DocLibController(JdbcTemplate db, AuditWriter audit, ActivityExtraStore extra) { this.db = db; this.audit = audit; this.extra = extra; }

  private static final String VIEW_SQL =
    "SELECT d.id, d.title, d.content_html, d.version, d.updated_at, d.category_id, " +
    "(SELECT c.name FROM act_category c WHERE c.id = d.category_id AND COALESCE(c.scope,'ACTIVITY') = 'DOC') AS category_name, " +
    "(SELECT count(*) FROM act_doc_bind b WHERE b.doc_id = d.id) AS used_count, " +
    "(SELECT COALESCE(string_agg(a.title, '、' ORDER BY a.created_at DESC), '') FROM act_doc_bind b2 JOIN act_activity a ON a.id = b2.activity_id WHERE b2.doc_id = d.id AND a.deleted = 0) AS used_titles, " +
    "(SELECT COALESCE(json_agg(b3.activity_id)::text, '[]') FROM act_doc_bind b3 WHERE b3.doc_id = d.id) AS bound_act_ids_json " +
    "FROM doc_lib d ORDER BY d.updated_at DESC LIMIT 300";

  private Long validDocCategory(Object val) {
    if (val == null || String.valueOf(val).isBlank() || "null".equals(String.valueOf(val))) return null;
    Long cid = Long.valueOf(String.valueOf(val));
    Integer c = db.queryForObject("SELECT count(*) FROM act_category WHERE id = ? AND scope = 'DOC'", Integer.class, cid);
    if (c == null || c == 0) throw new IllegalArgumentException("所选文档分类不存在");
    return cid; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<Object> list() { return ApiResponse.ok(db.queryForList(VIEW_SQL)); }

  @GetMapping("/{id}")
  @Requires("activity:read")
  public ApiResponse<Object> get(@PathVariable long id) {
    List<Map<String,Object>> r = db.queryForList("SELECT id, title, content_html, category_id, version FROM doc_lib WHERE id = ?", id);
    return r.isEmpty() ? ApiResponse.fail(ErrorCode.NOT_FOUND.code, "文档不存在") : ApiResponse.ok(r.get(0)); }

  @PostMapping("")
  @Requires("form:write")
  public ApiResponse<Object> create(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String title = body.get("title") == null ? "" : String.valueOf(body.get("title")).trim();
    String html = body.get("contentHtml") == null ? "" : String.valueOf(body.get("contentHtml"));
    if (title.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "文档标题必填");
    if (title.length() > 200) title = title.substring(0, 200);
    Long cid;
    try { cid = validDocCategory(body.get("categoryId")); }
    catch (IllegalArgumentException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    db.update("INSERT INTO doc_lib(id, title, content_html, category_id, version, created_by) VALUES (?,?,?,?,1,?)", id, title, HtmlSanitizer.clean(html), cid, Long.parseLong(p.userId()));
    audit.write(Long.parseLong(p.userId()), p.role(), "doc:create", "doc", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("id", String.valueOf(id))); }

  @PutMapping("/{id}")
  @Requires("form:write")
  public ApiResponse<Object> update(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (db.queryForList("SELECT id FROM doc_lib WHERE id = ?", id).isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "文档不存在");
    String title = body.get("title") == null ? "" : String.valueOf(body.get("title")).trim();
    String html = body.get("contentHtml") == null ? "" : String.valueOf(body.get("contentHtml"));
    if (title.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "文档标题必填");
    if (title.length() > 200) title = title.substring(0, 200);
    Long cid = null;
    if (body.containsKey("categoryId")) {
      try { cid = validDocCategory(body.get("categoryId")); }
      catch (IllegalArgumentException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
      db.update("UPDATE doc_lib SET title = ?, content_html = ?, category_id = ?, version = version + 1, updated_at = now() WHERE id = ?", title, HtmlSanitizer.clean(html), cid, id);
    } else {
      db.update("UPDATE doc_lib SET title = ?, content_html = ?, version = version + 1, updated_at = now() WHERE id = ?", title, HtmlSanitizer.clean(html), id);
    }
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "doc:update", "doc", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("updated", true)); }

  @PutMapping("/{id}/bind-activities")
  @Requires("activity:update")
  public ApiResponse<Object> bindActivities(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    java.util.List<Long> ids = new java.util.ArrayList<>();
    Object raw = body.get("activityIds");
    if (raw instanceof List<?> list) for (Object o : list) { if (o != null && !String.valueOf(o).isBlank()) try { ids.add(Long.valueOf(String.valueOf(o))); } catch (Exception ignored) {} }
    String err;
    try { err = extra.bindDocToActivities(id, ids); }
    catch (IllegalStateException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    if (err != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "doc:bind_activities", "doc", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("saved", true)); }

  @DeleteMapping("/{id}")
  @Requires("form:write")
  public ApiResponse<Object> delete(@PathVariable long id, HttpServletRequest req) {
    Long used = db.queryForObject("SELECT count(*) FROM act_doc_bind WHERE doc_id = ?", Long.class, id);
    if (used != null && used > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该文档正被 " + used + " 个活动绑定使用，请先在活动或文档解绑后再删除");
    db.update("DELETE FROM doc_lib WHERE id = ?", id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "doc:delete", "doc", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("deleted", true)); }
}
