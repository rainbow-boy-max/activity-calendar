package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 分类树管理：按 scope 隔离（ACTIVITY 活动分类 / DOC 文档分类），最多三级 */
@RestController
@RequestMapping("/api/b/categories")
public class CategoryAdminController {
  private final JdbcTemplate db;
  private final AuditWriter audit;
  public CategoryAdminController(JdbcTemplate db, AuditWriter audit) { this.db = db; this.audit = audit; }

  private static String normScope(String s) { return "DOC".equals(s) ? "DOC" : ("FORM".equals(s) ? "FORM" : "ACTIVITY"); }
  private static String bodyScope(Map<String,Object> b) { return b.get("scope") != null ? normScope(String.valueOf(b.get("scope"))) : "ACTIVITY"; }

  private List<Map<String,Object>> allRows(String scope) {
    scope = normScope(scope);
    String usedSub = "DOC".equals(scope)
      ? "(SELECT count(*) FROM doc_lib d WHERE d.category_id = c.id)"
      : ("FORM".equals(scope) ? "(SELECT count(*) FROM form_lib f WHERE f.category_id = c.id AND COALESCE(f.status, 'PUBLISHED') <> 'DELETED')" : "(SELECT count(*) FROM act_activity a WHERE a.category_id = c.id AND a.deleted = 0)");
    return db.queryForList("SELECT c.id, c.name, c.parent_id, COALESCE(c.sort,0) AS sort, COALESCE(c.status,1) AS status, " +
      usedSub + " AS used_count FROM act_category c WHERE COALESCE(c.scope,'ACTIVITY') = ? ORDER BY COALESCE(c.sort,0), c.id", scope); }
  private Map<Long, Map<String,Object>> byId(List<Map<String,Object>> rows) {
    Map<Long, Map<String,Object>> m = new HashMap<>();
    for (Map<String,Object> r : rows) m.put(((Number) r.get("id")).longValue(), r);
    return m; }
  private int depthOf(long id, Map<Long, Map<String,Object>> map) {
    int d = 0; long cur = id; Set<Long> seen = new HashSet<>();
    while (cur != 0 && seen.add(cur) && d < 20) {
      Map<String,Object> n = map.get(cur); if (n == null) break; d++;
      Object p = n.get("parent_id"); cur = p == null ? 0 : ((Number) p).longValue(); }
    return d; }
  private int subtreeHeight(long id) {
    List<Long> kids = db.queryForList("SELECT id FROM act_category WHERE parent_id = ?", Long.class, id);
    int max = 0; for (Long k : kids) max = Math.max(max, subtreeHeight(k)); return 1 + max; }
  private boolean isDescendant(long ancestor, long candidate, Map<Long, Map<String,Object>> map) {
    long cur = candidate; int guard = 0;
    while (cur != 0 && guard++ < 20) {
      if (cur == ancestor) return true;
      Map<String,Object> n = map.get(cur); if (n == null) break;
      Object p = n.get("parent_id"); cur = p == null ? 0 : ((Number) p).longValue(); }
    return false; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<Object> list(@RequestParam(defaultValue = "ACTIVITY") String scope) {
    return ApiResponse.ok(rowsFor(scope)); }

  private List<Map<String,Object>> rowsFor(String scope) {
    scope = normScope(scope);
    List<Map<String,Object>> rows = allRows(scope), out = new ArrayList<>();
    Map<Long, Map<String,Object>> map = byId(rows);
    for (Map<String,Object> r : rows) {
      long id = ((Number) r.get("id")).longValue();
      Long pid = r.get("parent_id") == null ? null : ((Number) r.get("parent_id")).longValue();
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", id); m.put("name", r.get("name")); m.put("parentId", pid);
      m.put("sort", ((Number) r.get("sort")).intValue()); m.put("status", r.get("status")); m.put("scope", scope);
      m.put("depth", depthOf(id, map)); m.put("usedCount", r.get("used_count"));
      m.put("childCount", db.queryForObject("SELECT count(*) FROM act_category WHERE parent_id = ?", Long.class, id));
      out.add(m); }
    return out; }

  @PostMapping("")
  @Requires("activity:update")
  public ApiResponse<Object> add(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String scope = bodyScope(body);
    String name = body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
    if (name.isEmpty() || name.length() > 20) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "分类名需为 1-20 字");
    Long pid = body.get("parentId") == null || String.valueOf(body.get("parentId")).isBlank() ? null : Long.valueOf(String.valueOf(body.get("parentId")));
    List<Map<String,Object>> rows = allRows(scope); Map<Long, Map<String,Object>> map = byId(rows);
    int depth = 1;
    if (pid != null) {
      if (!map.containsKey(pid)) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "上级分类不存在或不在同一分类体系内");
      depth = depthOf(pid, map) + 1;
      if (depth > 3) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "最多支持三级分类，不能再添加下级分类"); }
    int sibs = pid == null
      ? db.queryForObject("SELECT count(*) FROM act_category WHERE COALESCE(scope,'ACTIVITY') = ? AND parent_id IS NULL AND name = ?", Integer.class, scope, name)
      : db.queryForObject("SELECT count(*) FROM act_category WHERE COALESCE(scope,'ACTIVITY') = ? AND parent_id = ? AND name = ?", Integer.class, scope, pid, name);
    if (sibs > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "同级下已存在同名分类");
    Integer mx = db.queryForObject("SELECT COALESCE(MAX(sort),0) FROM act_category WHERE COALESCE(scope,'ACTIVITY') = ?", Integer.class, scope);
    Long id = db.queryForObject("INSERT INTO act_category(name, parent_id, sort, status, scope) VALUES (?,?,?,1,?) RETURNING id", Long.class, name, pid, (mx == null ? 0 : mx) + 1, scope);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "category:create", "category", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(rowsFor(scope)); }

  @PutMapping("/{id}")
  @Requires("activity:update")
  public ApiResponse<Object> update(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    String scope = bodyScope(body);
    List<Map<String,Object>> rows = allRows(scope); Map<Long, Map<String,Object>> map = byId(rows);
    if (!map.containsKey(id)) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "该分类体系下不存在此分类");
    String name = body.get("name") == null ? String.valueOf(map.get(id).get("name")) : String.valueOf(body.get("name")).trim();
    if (name.isEmpty() || name.length() > 20) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "分类名需为 1-20 字");
    Long pid = body.containsKey("parentId")
      ? (body.get("parentId") == null || String.valueOf(body.get("parentId")).isBlank() ? null : Long.valueOf(String.valueOf(body.get("parentId"))))
      : (map.get(id).get("parent_id") == null ? null : ((Number) map.get(id).get("parent_id")).longValue());
    if (pid != null) {
      if (pid.equals(id)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "上级分类不能是自身");
      if (!map.containsKey(pid)) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "上级分类不存在或不在同一分类体系内");
      if (isDescendant(id, pid, map)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "不能把分类移动到它自己的下级分类下");
      int newDepth = depthOf(pid, map) + 1;
      if (newDepth + subtreeHeight(id) - 1 > 3) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "移动后层级将超过三级上限（最多三级分类）"); }
    int sibs = pid == null
      ? db.queryForObject("SELECT count(*) FROM act_category WHERE COALESCE(scope,'ACTIVITY') = ? AND parent_id IS NULL AND name = ? AND id <> ?", Integer.class, scope, name, id)
      : db.queryForObject("SELECT count(*) FROM act_category WHERE COALESCE(scope,'ACTIVITY') = ? AND parent_id = ? AND name = ? AND id <> ?", Integer.class, scope, pid, name, id);
    if (sibs > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "同级下已存在同名分类");
    int sort = body.get("sort") == null ? ((Number) map.get(id).get("sort")).intValue() : Integer.parseInt(String.valueOf(body.get("sort")));
    db.update("UPDATE act_category SET name = ?, parent_id = ?, sort = ? WHERE id = ?", name, pid, sort, id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "category:update", "category", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(rowsFor(scope)); }

  @DeleteMapping("/{id}")
  @Requires("activity:update")
  public ApiResponse<Object> delete(@PathVariable long id, @RequestParam(defaultValue = "ACTIVITY") String scope, HttpServletRequest req) {
    scope = normScope(scope);
    boolean found = allRows(scope).stream().anyMatch(r -> ((Number) r.get("id")).longValue() == id);
    if (!found) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "该分类体系下不存在此分类");
    Long kids = db.queryForObject("SELECT count(*) FROM act_category WHERE parent_id = ?", Long.class, id);
    if (kids != null && kids > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该分类下还有 " + kids + " 个子分类，请先删除或移走子分类");
    Long used = "DOC".equals(scope)
      ? db.queryForObject("SELECT count(*) FROM doc_lib WHERE category_id = ?", Long.class, id)
      : ("FORM".equals(scope) ? db.queryForObject("SELECT count(*) FROM form_lib WHERE category_id = ?", Long.class, id) : db.queryForObject("SELECT count(*) FROM act_activity WHERE category_id = ? AND deleted = 0", Long.class, id));
    if (used != null && used > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该分类已被 " + used + (scope.equals("DOC") ? " 篇文档使用" : (scope.equals("FORM") ? " 个表单使用" : " 个活动使用")) + "，请先调整归属后再删除");
    db.update("DELETE FROM act_category WHERE id = ?", id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "category:delete", "category", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(rowsFor(scope)); }
}
