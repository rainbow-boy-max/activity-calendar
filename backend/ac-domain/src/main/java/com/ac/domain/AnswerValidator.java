package com.ac.domain;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** 服务端答案校验：不信任前端。按 Schema 逐字段验证类型/必填/选项白名单/长度 */
public class AnswerValidator {
  private final ObjectMapper mapper = new ObjectMapper();
  public List<String> validate(String schemaJson, Map<String, String> answers) {
    List<String> errors = new ArrayList<>();
    JsonNode fields;
    try { fields = mapper.readTree(schemaJson).get("fields"); }
    catch (Exception e) { return List.of("schema 不合法"); }
    if (fields == null) return List.of("schema 缺少 fields");
    for (JsonNode f : fields) {
      String key = f.get("key").asText();
      String type = f.get("type").asText();
      boolean required = f.has("required") && f.get("required").asBoolean();
      String val = answers.get(key);
      boolean empty = val == null || val.isBlank();
      if (empty) { if (required) errors.add(key + ": 必填"); continue; }
      boolean isMedia = "image".equals(type) || "video".equals(type) || "file".equals(type);
      if (!isMedia && val.length() > 500) { errors.add(key + ": 超长"); continue; }
      if (isMedia && val.length() > 4000) { errors.add(key + ": 文件列表过长"); continue; }
      switch (type) {
        case "phone": if (!val.matches("1\\d{10}")) errors.add(key + ": 手机号格式错误"); break;
        case "idcard": if (!IdcardChecksum.valid(val)) errors.add(key + ": 身份证校验位错误"); break;
        case "number": try { Double.parseDouble(val); } catch (NumberFormatException e) { errors.add(key + ": 数字格式错误"); } break;
        case "date": if (!val.matches("\\d{4}-\\d{2}-\\d{2}")) errors.add(key + ": 日期格式应为 yyyy-MM-dd"); break;
        case "time": if (!val.matches("\\d{2}:\\d{2}")) errors.add(key + ": 时间格式应为 HH:mm"); break;
        case "radio": case "select":
          if (!optionAllowed(f, val)) errors.add(key + ": 选项不在白名单"); break;
        case "checkbox": case "multiselect":
          for (String part : val.split(",")) if (!optionAllowed(f, part.trim())) errors.add(key + ": 选项不在白名单: " + part);
          break;
        default: break; } }
    return errors; }
  private boolean optionAllowed(JsonNode f, String val) {
    JsonNode opts = f.get("options");
    if (opts == null) return false;
    Iterator<JsonNode> it = opts.iterator();
    while (it.hasNext()) if (it.next().asText().equals(val)) return true;
    return false; }
}
