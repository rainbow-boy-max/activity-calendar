package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.crypto.CipherProvider;
import com.ac.security.JwtService;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 报名专属文档：仅验证该活动有效报名后才返回富文本正文；另提供站点匹配预检接口 */
@RestController
@RequestMapping("/api/c/activities")
public class MemberDocClientController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final JwtService jwt;
  public MemberDocClientController(JdbcTemplate db, CipherProvider cipher, JwtService jwt) { this.db = db; this.cipher = cipher; this.jwt = jwt; }

  @PostMapping("/{code}/member-docs")
  public ApiResponse<Object> unlock(@PathVariable String code, @RequestBody(required=false) Map<String,Object> body, @RequestHeader(value="Authorization", required=false) String auth) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid != null) {
      List<Map<String,Object>> acts = db.queryForList("SELECT id FROM act_activity WHERE code = ? AND deleted = 0", code);
      if (acts.isEmpty()) return ApiResponse.fail(4001, "活动不存在");
      long aid = ((Number) acts.get(0).get("id")).longValue();
      List<Map<String,Object>> regs = db.queryForList("SELECT id, status FROM reg_registration WHERE activity_id = ? AND user_id = ? AND deleted = 0 AND status NOT IN ('CANCELLED','REJECTED') ORDER BY created_at DESC LIMIT 1", aid, uid);
      if (regs.isEmpty()) return ApiResponse.fail(3001, "您尚未报名该活动，报名成功后即可解锁专属资料");
    } else {
      Map<String,Object> b = body == null ? Map.of() : body;
      CAccountSupport.verifyRegAccess(db, cipher, code, str(b.get("retrieveCode")), str(b.get("phoneTail4")));
    }
    List<Map<String,Object>> rows = db.queryForList(
      "SELECT d.id, d.title, d.content_html AS \"contentHtml\", d.version, (SELECT c.name FROM act_category c WHERE c.id = d.category_id AND c.scope = 'DOC') AS \"categoryName\" FROM act_doc_bind b JOIN doc_lib d ON d.id = b.doc_id JOIN act_activity a ON a.id = b.activity_id WHERE a.code = ? ORDER BY b.sort, d.id", code);
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", String.valueOf(r.get("id"))); m.put("title", r.get("title"));
      m.put("contentHtml", r.get("contentHtml")); m.put("version", r.get("version")); m.put("categoryName", r.get("categoryName"));
      out.add(m); }
    return ApiResponse.ok(Map.of("docs", out, "count", out.size())); }

  @GetMapping("/{code}/eligibility")
  public ApiResponse<Object> eligibility(@PathVariable String code, @RequestHeader(value="Authorization", required=false) String auth) {
    List<Map<String,Object>> a = db.queryForList("SELECT id, scope_type FROM act_activity WHERE code = ? AND deleted = 0", code);
    if (a.isEmpty()) return ApiResponse.fail(4001, "活动不存在");
    long aid = ((Number) a.get(0).get("id")).longValue();
    String scope = String.valueOf(a.get(0).get("scope_type"));
    List<Map<String,Object>> sites = db.queryForList("SELECT s.id, s.name FROM act_site_bind b JOIN site_def s ON s.id = b.site_id WHERE b.activity_id = ? ORDER BY s.sort, s.id", aid);
    List<String> names = new ArrayList<>(), sids = new ArrayList<>();
    for (Map<String,Object> s : sites) { names.add(String.valueOf(s.get("name"))); sids.add(String.valueOf(s.get("id"))); }
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    List<Long> userSiteIds = uid == null ? List.of() : db.queryForList("SELECT site_id FROM c_user_site WHERE user_id = ?", Long.class, uid);
    List<Long> actSiteIds = sites.stream().map(s -> ((Number) s.get("id")).longValue()).toList();
    boolean overlap = userSiteIds.stream().anyMatch(actSiteIds::contains);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("scopeType", scope); out.put("siteIds", sids); out.put("siteNames", names);
    out.put("loggedIn", uid != null);
    out.put("matched", "PUBLIC".equals(scope) || ("SITE".equals(scope) && uid != null && overlap));
    return ApiResponse.ok(out); }

  private static String str(Object v) { return v == null ? null : String.valueOf(v); }
}
