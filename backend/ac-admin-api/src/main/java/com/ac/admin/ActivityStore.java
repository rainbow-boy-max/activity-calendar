package com.ac.admin;
import com.ac.domain.HtmlSanitizer;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ActivityStore {
  private final JdbcTemplate db;
  public ActivityStore(JdbcTemplate db) { this.db = db; }
  private static final String SELECT_BASE =
      "SELECT a.id, a.code, a.title, a.summary, a.cover_url, a.location, a.content_html, a.status, a.quota_total, a.quota_used, " +
      "a.form_template_id, a.category, a.category_id, a.scope_type, a.voucher_enabled, a.voucher_form_id, a.recur_enabled, a.recur_interval, a.recur_unit, a.auto_next, a.recur_until, a.limit_enabled, a.limit_max, a.limit_scope, a.start_at, a.end_at, a.reg_start_at, a.reg_end_at, a.session_minutes, a.rest_minutes, a.cycle_reg_mode, a.voucher_window, a.voucher_need_approved, a.reg_edit_enabled, a.reg_edit_max, a.voucher_edit_enabled, a.voucher_edit_max, a.reward_enabled, a.reward_type, a.reward_name, a.created_at, " +
      "(SELECT COALESCE(jsonb_array_length(fl.schema->'fields'), 0) FROM form_lib fl WHERE fl.id = a.form_template_id) AS field_count, " +
      "(SELECT fl2.name FROM form_lib fl2 WHERE fl2.id = a.form_template_id) AS form_name, " +
      "(SELECT COALESCE(string_agg(s.name, '、' ORDER BY s.sort, s.id), '') FROM act_site_bind b JOIN site_def s ON s.id = b.site_id WHERE b.activity_id = a.id) AS site_names, " +
      "(SELECT COALESCE(json_agg(b.site_id)::text, '[]') FROM act_site_bind b WHERE b.activity_id = a.id) AS site_ids_json, " +
      "(SELECT count(*) FROM act_doc_bind db2 WHERE db2.activity_id = a.id) AS member_doc_count " +
      "FROM act_activity a ";
  public long create(String title, String summary, String coverUrl, String location, String contentHtml, int quota,
                     String startAt, String endAt, String regStartAt, String regEndAt, String category, long owner) {
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    String code = "AC" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    String cat = (category == null || category.isBlank()) ? "其他" : category.trim().substring(0, Math.min(32, category.trim().length()));
    db.update("INSERT INTO act_activity(id, code, title, summary, cover_url, location, content_html, quota_total, quota_used, status, start_at, end_at, reg_start_at, reg_end_at, category, owner_user_id) VALUES (?,?,?,?,?,?,?,?,0,'DRAFT',?::timestamptz,?::timestamptz,?::timestamptz,?::timestamptz,?,?)",
        id, code, title, summary, coverUrl, location, HtmlSanitizer.clean(contentHtml), quota, startAt, endAt, regStartAt, regEndAt, cat, owner);
    return id; }
  public void updateBasic(long id, String title, String summary, String coverUrl, String location, String contentHtml, int quota,
                          String startAt, String endAt, String regStartAt, String regEndAt, String category) {
    String cat = (category == null || category.isBlank()) ? "其他" : category.trim().substring(0, Math.min(32, category.trim().length()));
    db.update("UPDATE act_activity SET title=?, summary=?, cover_url=?, location=?, content_html=?, quota_total=?, start_at=?::timestamptz, end_at=?::timestamptz, reg_start_at=?::timestamptz, reg_end_at=?::timestamptz, category=?, updated_at=now() WHERE id=?",
        title, summary, coverUrl, location, HtmlSanitizer.clean(contentHtml), quota, startAt, endAt, regStartAt, regEndAt, cat, id); }
  public void deleteDraft(long id) { db.update("DELETE FROM act_activity WHERE id = ? AND status = 'DRAFT' AND quota_used = 0", id); }
  public void setReward(long id, int enabled, String type, String name) { db.update("UPDATE act_activity SET reward_enabled = ?, reward_type = ?, reward_name = ?, updated_at = now() WHERE id = ?", enabled, type, name, id); }
  public void bindForm(long id, Long formLibId) {
    db.update("UPDATE act_activity SET form_template_id = ?, updated_at = now() WHERE id = ?", formLibId, id); }
  public String statusOf(long id) {
    List<String> rs = db.queryForList("SELECT status FROM act_activity WHERE id = ? AND deleted = 0", String.class, id);
    return rs.isEmpty() ? null : rs.get(0); }
  public void setStatus(long id, String status) {
    db.update("UPDATE act_activity SET status = ?, published_at = CASE WHEN ? = 'PUBLISHED' THEN COALESCE(published_at, now()) ELSE published_at END, updated_at = now() WHERE id = ?", status, status, id); }
  public Map<String,Object> byId(long id) {
    List<Map<String,Object>> rs = db.queryForList(SELECT_BASE + "WHERE a.id = ? AND a.deleted = 0", id);
    return rs.isEmpty() ? null : shape(rs.get(0)); }
  public List<Map<String,Object>> list(String status, int limit, int offset) {
    List<Map<String,Object>> rs = (status == null || status.isBlank() || "ALL".equals(status))
      ? db.queryForList(SELECT_BASE + "WHERE a.deleted = 0 ORDER BY a.created_at DESC LIMIT ? OFFSET ?", limit, offset)
      : db.queryForList(SELECT_BASE + "WHERE a.deleted = 0 AND a.status = ? ORDER BY a.created_at DESC LIMIT ? OFFSET ?", status, limit, offset);
    return rs.stream().map(ActivityStore::shape).toList(); }
  private static Map<String,Object> shape(Map<String,Object> r) {
    Map<String,Object> m = new java.util.LinkedHashMap<>(r);
    m.put("start_at", iso(r.get("start_at"))); m.put("end_at", iso(r.get("end_at"))); m.put("reg_start_at", iso(r.get("reg_start_at"))); m.put("reg_end_at", iso(r.get("reg_end_at")));
    m.put("created_at", iso(r.get("created_at"))); m.put("recur_until", iso(r.get("recur_until")));
    return m; }
  private static String iso(Object o) { return o instanceof Timestamp t ? t.toInstant().toString() : null; }
}
