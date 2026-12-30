package com.ac.admin;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class FormLibStore {
  private final JdbcTemplate db;
  private final ObjectMapper mapper = new ObjectMapper();
  public FormLibStore(JdbcTemplate db) { this.db = db; }
  private static final String BASE =
      "SELECT f.id, f.name, f.version, f.status, f.kind, f.schema::text AS schema, f.updated_at, f.category_id, " +
      "(SELECT c.name FROM act_category c WHERE c.id = f.category_id) AS category_name, " +
      "COALESCE(jsonb_array_length(f.schema->'fields'), 0) AS field_count, " +
      "(SELECT count(*) FROM act_activity a WHERE (a.form_template_id = f.id OR a.voucher_form_id = f.id) AND a.deleted = 0) AS used_count, " +
      "COALESCE((SELECT json_agg(json_build_object('id', a.id, 'title', a.title, 'status', a.status, 'deleted', a.deleted) ORDER BY a.updated_at DESC) FROM act_activity a WHERE a.form_template_id = f.id OR a.voucher_form_id = f.id), '[]'::json) AS bound_acts " +
      "FROM form_lib f ";
  private List<Map<String,Object>> shape(List<Map<String,Object>> rows) {
    for (Map<String,Object> row : rows) {
      Object ba = row.get("bound_acts");
      if (ba == null) { row.put("bound_acts", new java.util.ArrayList<>()); continue; }
      try {
        String json = ba instanceof org.postgresql.util.PGobject ? String.valueOf(((org.postgresql.util.PGobject) ba).getValue()) : String.valueOf(ba);
        row.put("bound_acts", mapper.readValue(json, new TypeReference<List<Map<String,Object>>>() {}));
      } catch (Exception e) { row.put("bound_acts", new java.util.ArrayList<>()); }
    }
    return rows;
  }
  public List<Map<String,Object>> list() { return shape(db.queryForList(BASE + "WHERE COALESCE(f.status, 'PUBLISHED') <> 'DELETED' ORDER BY f.updated_at DESC LIMIT 300")); }
  public List<Map<String,Object>> list(String kind) { return kind == null || kind.isBlank() ? list() : shape(db.queryForList(BASE + "WHERE COALESCE(f.status, 'PUBLISHED') <> 'DELETED' AND f.kind = ? ORDER BY f.updated_at DESC LIMIT 300", kind)); }
  public Map<String,Object> byId(long id) {
    List<Map<String,Object>> rs = shape(db.queryForList(BASE + "WHERE f.id = ? AND COALESCE(f.status, 'PUBLISHED') <> 'DELETED'", id));
    return rs.isEmpty() ? null : rs.get(0); }
  public long create(String name, String schemaJson, long editor) { return create(name, schemaJson, editor, "REGISTER"); }
  public long create(String name, String schemaJson, long editor, String kind) { return create(name, schemaJson, editor, kind, null); }
  public long create(String name, String schemaJson, long editor, String kind, Long categoryId) {
    long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    db.update("INSERT INTO form_lib(id, name, schema, version, status, kind, created_by, category_id) VALUES (?,?,?::jsonb,1,'PUBLISHED',?,?,?)",
        id, name, schemaJson, (kind == null || kind.isBlank() ? "REGISTER" : kind), editor, categoryId);
    return id; }
  public void update(long id, String name, String schemaJson) { update(id, name, schemaJson, null); }
  public void update(long id, String name, String schemaJson, Long categoryId) {
    db.update("UPDATE form_lib SET name = COALESCE(?, name), schema = ?::jsonb, category_id = ?, version = version + 1, updated_at = now() WHERE id = ?",
        name, schemaJson, categoryId, id); }
  public void updateCategory(long id, Long categoryId) {
    db.update("UPDATE form_lib SET category_id = ?, updated_at = now() WHERE id = ?", categoryId, id); }
  public long usedCount(long id) {
    Long c = db.queryForObject("SELECT count(*) FROM act_activity WHERE (form_template_id = ? OR voucher_form_id = ?) AND deleted = 0", Long.class, id, id);
    return c == null ? 0 : c; }
  /** 软删除：列表隐藏、不可新绑定，但保留 schema 供历史凭证/历史报名读取字段标题与类型 */
  public void delete(long id) { db.update("UPDATE form_lib SET status = 'DELETED', updated_at = now() WHERE id = ?", id); }
}