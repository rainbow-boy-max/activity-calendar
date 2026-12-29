package com.ac.admin;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FormLibStore {
  private final JdbcTemplate db;
  public FormLibStore(JdbcTemplate db) { this.db = db; }
  private static final String BASE =
      "SELECT f.id, f.name, f.version, f.status, f.kind, f.schema::text AS schema, f.updated_at, " +
      "COALESCE(jsonb_array_length(f.schema->'fields'), 0) AS field_count, " +
      "(SELECT count(*) FROM act_activity a WHERE a.form_template_id = f.id AND a.deleted = 0) AS used_count " +
      "FROM form_lib f ";
  public List<Map<String,Object>> list() { return db.queryForList(BASE + "ORDER BY f.updated_at DESC LIMIT 300"); }
  public List<Map<String,Object>> list(String kind) { return kind == null || kind.isBlank() ? list() : db.queryForList(BASE + "WHERE f.kind = ? ORDER BY f.updated_at DESC LIMIT 300", kind); }
  public Map<String,Object> byId(long id) {
    List<Map<String,Object>> rs = db.queryForList(BASE + "WHERE f.id = ?", id);
    return rs.isEmpty() ? null : rs.get(0); }
  public long create(String name, String schemaJson, long editor) { return create(name, schemaJson, editor, "REGISTER"); }
  public long create(String name, String schemaJson, long editor, String kind) {
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    db.update("INSERT INTO form_lib(id, name, schema, version, status, kind, created_by) VALUES (?,?,?::jsonb,1,'PUBLISHED',?,?)",
        id, name, schemaJson, (kind == null || kind.isBlank() ? "REGISTER" : kind), editor);
    return id; }
  public void update(long id, String name, String schemaJson) {
    db.update("UPDATE form_lib SET name = COALESCE(?, name), schema = ?::jsonb, version = version + 1, updated_at = now() WHERE id = ?",
        name, schemaJson, id); }
  public long usedCount(long id) {
    Long c = db.queryForObject("SELECT count(*) FROM act_activity WHERE form_template_id = ? AND deleted = 0", Long.class, id);
    return c == null ? 0 : c; }
  public void delete(long id) { db.update("DELETE FROM form_lib WHERE id = ?", id); }
}