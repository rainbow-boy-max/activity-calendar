package com.ac.admin;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ActivityExtraStore {
  private final JdbcTemplate db;
  private final FormLibStore formLibStore;
  public ActivityExtraStore(JdbcTemplate db, FormLibStore formLibStore) { this.db = db; this.formLibStore = formLibStore; }

  /** 返回错误信息，null 表示成功 */
  public String applyCategory(long activityId, Object categoryIdVal, String fallbackName) {
    if (categoryIdVal == null || String.valueOf(categoryIdVal).isBlank()) return null;
    long cid;
    try { cid = Long.parseLong(String.valueOf(categoryIdVal)); } catch (NumberFormatException e) { return "分类 ID 不合法"; }
    List<String> names = db.queryForList("SELECT name FROM act_category WHERE id = ? AND COALESCE(scope,'ACTIVITY') = 'ACTIVITY'", String.class, cid);
    if (names.isEmpty()) return "所选活动分类不存在";
    db.update("UPDATE act_activity SET category_id = ?, category = ? WHERE id = ?", cid, names.get(0), activityId);
    return null; }

  public String applyScopeAndSites(long activityId, String scopeType, List<Long> siteIds) {
    if (!"PUBLIC".equals(scopeType) && !"SITE".equals(scopeType)) return "请先选择是否为站点专属活动（无站点活动或站点专属活动）";
    List<Long> clean = siteIds == null ? List.of() : siteIds.stream().filter(Objects::nonNull).distinct().toList();
    if ("SITE".equals(scopeType) && clean.isEmpty()) return "站点专属活动至少需要绑定 1 个站点（可多选）";
    for (Long sid : clean) {
      Long c = db.queryForObject("SELECT count(*) FROM site_def WHERE id = ? AND status = 1", Long.class, sid);
      if (c == null || c == 0) return "所选站点不存在或已停用：" + sid; }
    db.update("UPDATE act_activity SET scope_type = ?, updated_at = now() WHERE id = ?", scopeType, activityId);
    db.update("DELETE FROM act_site_bind WHERE activity_id = ?", activityId);
    if ("SITE".equals(scopeType)) for (Long sid : clean) db.update("INSERT INTO act_site_bind(activity_id, site_id) VALUES (?,?)", activityId, sid);
    return null; }

  @Transactional
  public void applyVoucher(long activityId, boolean enabled, Long voucherFormId, long editor) {
    Long formId = voucherFormId;
    if (formId != null) {
      List<String> kinds = db.queryForList("SELECT kind FROM form_lib WHERE id = ?", String.class, formId);
      if (kinds.isEmpty()) throw new IllegalArgumentException("所选凭证表单不存在"); }
    if (enabled && formId == null) {
      List<Long> cur = db.queryForList("SELECT voucher_form_id FROM act_activity WHERE id = ?", Long.class, activityId);
      formId = cur.isEmpty() ? null : cur.get(0); }
    if (enabled && formId == null) {
      formId = formLibStore.create("凭证表单-" + activityId, FormLibController.defaultVoucherSchema(), editor, "VOUCHER"); }
    db.update("UPDATE act_activity SET voucher_enabled = ?, voucher_form_id = COALESCE(?, voucher_form_id), updated_at = now() WHERE id = ?",
        enabled ? 1 : 0, formId, activityId); }

  public String applyVoucherSafe(long activityId, boolean enabled, Long voucherFormId, long editor) {
    return applyVoucherSafe(activityId, enabled, voucherFormId, editor, null, null); }
  public String applyVoucherSafe(long activityId, boolean enabled, Long voucherFormId, long editor, String window, Boolean needApproved) {
    try {
      applyVoucher(activityId, enabled, voucherFormId, editor);
      String w = window == null ? null : ("ACTIVITY_TIME".equals(window) ? "ACTIVITY_TIME" : ("AFTER_REG".equals(window) ? "AFTER_REG" : null));
      if (window != null && w == null) return "凭证提交窗口仅支持 AFTER_REG 或 ACTIVITY_TIME";
      if (w != null) db.update("UPDATE act_activity SET voucher_window = ? WHERE id = ?", w, activityId);
      if (needApproved != null) db.update("UPDATE act_activity SET voucher_need_approved = ? WHERE id = ?", needApproved ? 1 : 0, activityId);
      return null;
    }
    catch (IllegalArgumentException e) { return e.getMessage(); } }

  private static Long parseMs(Object v) {
    if (v == null) return null;
    String s = String.valueOf(v); if (s.isBlank() || "null".equals(s)) return null;
    try { return java.time.Instant.parse(s).toEpochMilli(); } catch (Exception e) {}
    if (v instanceof java.sql.Timestamp t) return t.getTime();
    try { return Long.parseLong(s); } catch (Exception e) { return null; }
  }
  private static Object pick(Map<String,Object> body, Map<String,Object> cur, String k, String ck) {
    if (body.containsKey(k)) return body.get(k);
    return cur == null ? null : cur.get(ck);
  }
  public String validateRules(Map<String,Object> body, Map<String,Object> cur) {
    Long s = parseMs(pick(body, cur, "startAt", "start_at")), e = parseMs(pick(body, cur, "endAt", "end_at"));
    Long rs = body.containsKey("regStartAt") ? parseMs(body.get("regStartAt")) : parseMs(cur == null ? null : cur.get("reg_start_at"));
    Long re = body.containsKey("regEndAt") ? parseMs(body.get("regEndAt")) : parseMs(cur == null ? null : cur.get("reg_end_at"));
    boolean recur = body.containsKey("recurEnabled") ? Boolean.TRUE.equals(body.get("recurEnabled")) : (cur != null && ((Number) cur.getOrDefault("recur_enabled", 0)).intValue() == 1);
    Integer sm = body.get("sessionMinutes") != null ? Integer.valueOf(String.valueOf(body.get("sessionMinutes"))) : (cur != null && cur.get("session_minutes") != null ? ((Number) cur.get("session_minutes")).intValue() : null);
    Integer rm = body.get("restMinutes") != null ? Integer.valueOf(String.valueOf(body.get("restMinutes"))) : (cur != null && cur.get("rest_minutes") != null ? ((Number) cur.get("rest_minutes")).intValue() : 0);
    String te = com.ac.domain.ActivityCycle.validateTiming(recur, s, e, rs, re, sm, rm);
    if (te != null) return te;
    String cm = body.get("cycleRegMode") != null ? String.valueOf(body.get("cycleRegMode")) : (cur != null && cur.get("cycle_reg_mode") != null ? String.valueOf(cur.get("cycle_reg_mode")) : "UNIFIED");
    if (!"UNIFIED".equals(cm) && !"PER_CYCLE".equals(cm)) return "周期报名方式仅支持 UNIFIED（统一报名）或 PER_CYCLE（每期独立截止）";
    Integer remMax = body.get("regEditMax") != null ? Integer.valueOf(String.valueOf(body.get("regEditMax"))) : (cur != null && cur.get("reg_edit_max") != null ? ((Number) cur.get("reg_edit_max")).intValue() : 1);
    if (remMax == null || remMax < 1 || remMax > 20) return "报名信息最多可修改次数需为 1-20 的整数";
    Integer vemMax = body.get("voucherEditMax") != null ? Integer.valueOf(String.valueOf(body.get("voucherEditMax"))) : (cur != null && cur.get("voucher_edit_max") != null ? ((Number) cur.get("voucher_edit_max")).intValue() : 1);
    if (vemMax == null || vemMax < 1 || vemMax > 20) return "凭证最多可修改次数需为 1-20 的整数";
    boolean lim = body.containsKey("limitEnabled") ? Boolean.TRUE.equals(body.get("limitEnabled")) : (cur != null && ((Number) cur.getOrDefault("limit_enabled", 0)).intValue() == 1);
    Integer lm = body.get("limitMax") != null ? Integer.valueOf(String.valueOf(body.get("limitMax"))) : (cur != null ? ((Number) cur.getOrDefault("limit_max", 1)).intValue() : 1);
    if (lim && (lm == null || lm < 1 || lm > 1000)) return "开启限制参与次数后，次数上限需为 1-1000 的整数";
    String scope = body.get("limitScope") != null ? String.valueOf(body.get("limitScope")) : "CYCLE";
    if (!"CYCLE".equals(scope) && !"TOTAL".equals(scope)) return "限制范围仅支持 CYCLE（每周期）或 TOTAL（累计）";
    return null;
  }
  public void applyRulesMerged(long id, Map<String,Object> body, Map<String,Object> cur) {
    java.util.Map<String,Object> merged = new java.util.HashMap<>();
    merged.put("recurEnabled", body.containsKey("recurEnabled") ? body.get("recurEnabled") : ((Number) cur.getOrDefault("recur_enabled", 0)).intValue() == 1);
    merged.put("cycleRegMode", body.containsKey("cycleRegMode") ? body.get("cycleRegMode") : cur.getOrDefault("cycle_reg_mode", "UNIFIED"));
    merged.put("regEditEnabled", body.containsKey("regEditEnabled") ? body.get("regEditEnabled") : ((Number) cur.getOrDefault("reg_edit_enabled", 1)).intValue() == 1);
    merged.put("regEditMax", body.containsKey("regEditMax") ? body.get("regEditMax") : cur.getOrDefault("reg_edit_max", 1));
    merged.put("voucherEditEnabled", body.containsKey("voucherEditEnabled") ? body.get("voucherEditEnabled") : ((Number) cur.getOrDefault("voucher_edit_enabled", 1)).intValue() == 1);
    merged.put("voucherEditMax", body.containsKey("voucherEditMax") ? body.get("voucherEditMax") : cur.getOrDefault("voucher_edit_max", 1));
    merged.put("sessionMinutes", body.containsKey("sessionMinutes") ? body.get("sessionMinutes") : cur.get("session_minutes"));
    merged.put("restMinutes", body.containsKey("restMinutes") ? body.get("restMinutes") : cur.getOrDefault("rest_minutes", 0));
    merged.put("recurInterval", body.containsKey("recurInterval") ? body.get("recurInterval") : cur.getOrDefault("recur_interval", 1));
    merged.put("recurUnit", body.containsKey("recurUnit") ? body.get("recurUnit") : cur.getOrDefault("recur_unit", "DAY"));
    merged.put("autoNext", body.containsKey("autoNext") ? body.get("autoNext") : ((Number) cur.getOrDefault("auto_next", 1)).intValue() == 1);
    Object ru = body.containsKey("recurUntil") ? body.get("recurUntil") : cur.get("recur_until");
    merged.put("recurUntil", ru == null ? null : String.valueOf(ru));
    merged.put("limitEnabled", body.containsKey("limitEnabled") ? body.get("limitEnabled") : ((Number) cur.getOrDefault("limit_enabled", 0)).intValue() == 1);
    merged.put("limitMax", body.containsKey("limitMax") ? body.get("limitMax") : cur.getOrDefault("limit_max", 1));
    merged.put("limitScope", body.containsKey("limitScope") ? body.get("limitScope") : cur.getOrDefault("limit_scope", "CYCLE"));
    applyRules(id, merged);
  }

  public void applyRules(long id, Map<String,Object> body) {
    boolean recur = body.containsKey("recurEnabled") ? Boolean.TRUE.equals(body.get("recurEnabled")) : false;
    Integer iv = body.get("recurInterval") == null ? 1 : Integer.valueOf(String.valueOf(body.get("recurInterval")));
    String unit = body.get("recurUnit") == null ? "DAY" : String.valueOf(body.get("recurUnit"));
    boolean autoNext = !body.containsKey("autoNext") || Boolean.TRUE.equals(body.get("autoNext"));
    String until = body.get("recurUntil") == null || String.valueOf(body.get("recurUntil")).isBlank() ? null : String.valueOf(body.get("recurUntil"));
    boolean lim = Boolean.TRUE.equals(body.get("limitEnabled"));
    int lm = body.get("limitMax") == null ? 1 : Integer.parseInt(String.valueOf(body.get("limitMax")));
    String scope = body.get("limitScope") == null ? (recur ? "CYCLE" : "TOTAL") : String.valueOf(body.get("limitScope"));
    Integer smin = body.get("sessionMinutes") != null && String.valueOf(body.get("sessionMinutes")).length() > 0 ? Integer.valueOf(String.valueOf(body.get("sessionMinutes"))) : null;
    int rmin = body.get("restMinutes") == null || String.valueOf(body.get("restMinutes")).isEmpty() ? 0 : Math.max(0, Integer.parseInt(String.valueOf(body.get("restMinutes"))));
    if (!recur) { until = null; unit = "DAY"; iv = 1; } else {
      until = null; unit = "DAY"; iv = Math.max(1, (int) Math.round(((smin == null ? 0 : smin) + rmin) / 1440.0));
    }
    String cmode = "PER_CYCLE".equals(String.valueOf(body.get("cycleRegMode"))) ? "PER_CYCLE" : "UNIFIED";
    int regEditEn = !body.containsKey("regEditEnabled") || Boolean.TRUE.equals(body.get("regEditEnabled")) ? 1 : 0;
    int regEditMax = body.get("regEditMax") == null ? 1 : Math.max(1, Math.min(20, Integer.parseInt(String.valueOf(body.get("regEditMax")))));
    int vEditEn = !body.containsKey("voucherEditEnabled") || Boolean.TRUE.equals(body.get("voucherEditEnabled")) ? 1 : 0;
    int vEditMax = body.get("voucherEditMax") == null ? 1 : Math.max(1, Math.min(20, Integer.parseInt(String.valueOf(body.get("voucherEditMax")))));
    db.update("UPDATE act_activity SET recur_enabled=?, recur_interval=?, recur_unit=?, auto_next=?, recur_until=?::timestamptz, session_minutes=?, rest_minutes=?, cycle_reg_mode=?, limit_enabled=?, limit_max=?, limit_scope=?, reg_edit_enabled=?, reg_edit_max=?, voucher_edit_enabled=?, voucher_edit_max=? WHERE id=?",
        recur ? 1 : 0, iv, unit, autoNext ? 1 : 0, until, recur ? smin : null, recur ? rmin : 0, recur ? cmode : "UNIFIED", lim ? 1 : 0, lm, scope, regEditEn, regEditMax, vEditEn, vEditMax, id);
  }

  public List<Map<String,Object>> listMemberDocs(long activityId) {
    return db.queryForList("SELECT d.id, d.title, d.version, d.updated_at FROM act_doc_bind b JOIN doc_lib d ON d.id = b.doc_id WHERE b.activity_id = ? ORDER BY b.sort, d.id", activityId); }

  @Transactional
  public String bindDocToActivities(long docId, List<Long> activityIds) {
    Long dc = db.queryForObject("SELECT count(*) FROM doc_lib WHERE id = ?", Long.class, docId);
    if (dc == null || dc == 0) return "文档不存在";
    List<Long> target = activityIds == null ? List.of() : activityIds.stream().distinct().toList();
    for (Long aid : target) {
      Long ac = db.queryForObject("SELECT count(*) FROM act_activity WHERE id = ? AND deleted = 0", Long.class, aid);
      if (ac == null || ac == 0) return "目标活动不存在：" + aid; }
    List<Long> oldBound = db.queryForList("SELECT activity_id FROM act_doc_bind WHERE doc_id = ? AND activity_id IN (SELECT id FROM act_activity WHERE deleted = 0)", Long.class, docId);
    for (Long oldAid : oldBound) {
      if (!target.contains(oldAid)) {
        db.update("DELETE FROM act_doc_bind WHERE activity_id = ? AND doc_id = ?", oldAid, docId); } }
    for (Long aid : target) {
      if (oldBound.contains(aid)) continue;
      Long cnt = db.queryForObject("SELECT count(*) FROM act_doc_bind WHERE activity_id = ?", Long.class, aid);
      if (cnt != null && cnt >= 5) {
        String t = db.queryForObject("SELECT title FROM act_activity WHERE id = ?", String.class, aid);
        throw new IllegalStateException("活动「" + t + "」已绑满 5 个文档，请先解绑其他文档"); }
      db.update("INSERT INTO act_doc_bind(activity_id, doc_id, sort) VALUES (?,?, COALESCE((SELECT MAX(sort) FROM act_doc_bind WHERE activity_id = ?), -1) + 1)", aid, docId, aid); }
    return null;
  }

  public String softDeleteActivity(long activityId) {
    List<Map<String,Object>> rows = db.queryForList("SELECT status FROM act_activity WHERE id = ? AND deleted = 0", activityId);
    if (rows.isEmpty()) return "活动不存在或已删除";
    String st = String.valueOf(rows.get(0).get("status"));
    Long activePub = db.queryForObject("SELECT count(*) FROM act_activity WHERE id = ? AND status = 'PUBLISHED' AND (end_at IS NULL OR end_at > now())", Long.class, activityId);
    if (activePub != null && activePub > 0) return "进行中的已发布活动请先「下架」后再删除";
    db.update("UPDATE act_activity SET deleted = 1, status = 'ARCHIVED', updated_at = now() WHERE id = ?", activityId);
    db.update("DELETE FROM act_doc_bind WHERE activity_id = ?", activityId);
    db.update("DELETE FROM act_site_bind WHERE activity_id = ?", activityId);
    return null;
  }

  @Transactional
  public String replaceMemberDocs(long activityId, List<Long> docIds) {
    List<Long> clean = docIds == null ? List.of() : docIds.stream().distinct().toList();
    if (clean.size() > 5) return "一个活动最多绑定 5 个内容（当前选择了 " + clean.size() + " 个）";
    for (Long id : clean) {
      Long c = db.queryForObject("SELECT count(*) FROM doc_lib WHERE id = ?", Long.class, id);
      if (c == null || c == 0) return "所选文档不存在：" + id; }
    db.update("DELETE FROM act_doc_bind WHERE activity_id = ?", activityId);
    int sort = 0;
    for (Long id : clean) db.update("INSERT INTO act_doc_bind(activity_id, doc_id, sort) VALUES (?,?,?)", activityId, id, sort++);
    db.update("UPDATE act_activity SET updated_at = now() WHERE id = ?", activityId);
    return null; }
}
