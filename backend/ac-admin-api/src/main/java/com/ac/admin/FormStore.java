package com.ac.admin;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.Map;
@Repository
public class FormStore {
  private final JdbcTemplate db;
  public FormStore(JdbcTemplate db) { this.db = db; }
  public long save(long activityId, String schemaJson, long editorId) {
    Integer cur = db.queryForObject("SELECT COALESCE(MAX(version),0) FROM frm_template WHERE activity_id = ?", Integer.class, activityId);
    long id = java.util.UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    db.update("INSERT INTO frm_template(id, activity_id, version, schema, status, created_by) VALUES (?,?,?,?::jsonb,'DRAFT',?)",
        id, activityId, (cur == null ? 0 : cur) + 1, schemaJson, editorId);
    db.update("UPDATE act_activity SET form_template_id = ? WHERE id = ?", id, activityId);
    return id; }
  public Map<String,Object> latest(long activityId) {
    List<Map<String,Object>> rs = db.queryForList(
        "SELECT id, activity_id, version, schema::text AS schema, status, created_at FROM frm_template WHERE activity_id = ? ORDER BY version DESC LIMIT 1", activityId);
    return rs.isEmpty() ? null : rs.get(0); }
}
