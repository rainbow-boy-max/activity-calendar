package com.ac.domain;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 动态表单 Schema 校验：15 种字段类型、敏感级、必填项、选项、key 唯一性与命名 */
public class FormSchemaValidator {
  public static final Set<String> TYPES = Set.of("text","textarea","number","radio","checkbox","select",
      "multiselect","date","time","phone","idcard","region","image","video","file","site_uid");
  public static final Set<String> LEVELS = Set.of("GENERAL","SENSITIVE","TOP");
  private static final Set<String> NEED_OPTIONS = Set.of("radio","checkbox","select","multiselect");
  private final ObjectMapper mapper = new ObjectMapper();
  public List<String> validate(String schemaJson) {
    List<String> errors = new ArrayList<>();
    JsonNode root;
    try { root = mapper.readTree(schemaJson); }
    catch (Exception e) { return List.of("schema 不是合法 JSON"); }
    JsonNode fields = root.get("fields");
    if (fields == null || !fields.isArray() || fields.isEmpty()) return List.of("fields 必须为非空数组");
    Set<String> keys = new HashSet<>();
    for (JsonNode f : fields) {
      String key = txt(f, "key"); String label = txt(f, "label"); String type = txt(f, "type");
      if (key == null || !key.matches("[a-z][a-z0-9_]{0,31}")) errors.add("字段 key 不合法: " + key);
      else if (!keys.add(key)) errors.add("字段 key 重复: " + key);
      if (label == null || label.isBlank()) errors.add(key + ": 缺少 label");
      if (type == null || !TYPES.contains(type)) { errors.add(key + ": 未知类型 " + type); continue; }
      String level = f.has("sensitiveLevel") ? f.get("sensitiveLevel").asText() : "GENERAL";
      if (!LEVELS.contains(level)) errors.add(key + ": 敏感级不合法 " + level);
      if (("name".equals(key) || (f.get("label") != null && f.get("label").asText().contains("\u59d3\u540d"))) && "GENERAL".equals(level))
        errors.add(key + ": 姓名字段属敏感信息，敏感级不得为 GENERAL");
      if (("phone".equals(type) || "idcard".equals(type)) && "GENERAL".equals(level))
        errors.add(key + ": " + type + " 属敏感字段，敏感级不得为 GENERAL");
      if ("site_uid".equals(type)) {
        String sid = txt(f, "siteId");
        if (sid == null || !sid.matches("\\d{1,19}")) errors.add(key + ": 站点用户ID字段缺少有效的 siteId（站点 ID）");
      }
      if (NEED_OPTIONS.contains(type)) {
        JsonNode opts = f.get("options");
        if (opts == null || !opts.isArray() || opts.isEmpty()) errors.add(key + ": " + type + " 必须提供 options"); }
      if ("image".equals(type) || "video".equals(type) || "file".equals(type)) {
        if ("GENERAL".equals(level)) errors.add(key + ": 媒体上传字段敏感级至少为 SENSITIVE");
        int maxCount = 1, minCount = 0;
        if (f.has("maxCount") && !f.get("maxCount").isNull()) {
          if (!f.get("maxCount").isIntegralNumber() || f.get("maxCount").asInt() < 1 || f.get("maxCount").asInt() > 9) errors.add(key + ": 最多上传数量需为 1-9 的整数");
          else maxCount = f.get("maxCount").asInt(); }
        if (f.has("minCount") && !f.get("minCount").isNull()) {
          if (!f.get("minCount").isIntegralNumber() || f.get("minCount").asInt() < 0 || f.get("minCount").asInt() > 9) errors.add(key + ": 最少上传数量需为 0-9 的整数");
          else minCount = f.get("minCount").asInt(); }
        if (minCount > maxCount) errors.add(key + ": 最少上传数量不能大于最多上传数量");
        if (f.has("maxSizeMB") && !f.get("maxSizeMB").isNull()) {
          if (!f.get("maxSizeMB").isIntegralNumber() || f.get("maxSizeMB").asInt() < 1 || f.get("maxSizeMB").asInt() > 20) errors.add(key + ": 单文件大小上限需为 1-20 MB 的整数（服务器上限 20MB）"); }
        if (f.has("acceptExts") && !f.get("acceptExts").isNull()) {
          if (!f.get("acceptExts").isArray() || f.get("acceptExts").size() == 0) errors.add(key + ": 允许的文件后缀至少选择 1 个");
          else for (JsonNode e : f.get("acceptExts")) if (!e.isTextual() || !e.asText().matches("[a-z0-9]{1,8}")) { errors.add(key + ": 文件后缀格式不合法（小写字母/数字，不含点）"); break; } } } }
    return errors; }
  private static String txt(JsonNode n, String k) { return n.has(k) && !n.get(k).isNull() ? n.get(k).asText() : null; }
}
