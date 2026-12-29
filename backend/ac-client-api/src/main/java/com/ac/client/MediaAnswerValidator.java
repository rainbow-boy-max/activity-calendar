package com.ac.client;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

/** 附件/图片/视频字段的服务端强校验：数量上下限、文件后缀白名单、单文件大小以 sys_media_item 真实 mime/size 为准 */
public final class MediaAnswerValidator {
  private MediaAnswerValidator() {}
  private static final Map<String,String> MIME_EXT = Map.ofEntries(
    Map.entry("image/jpeg","jpg"), Map.entry("image/jpg","jpg"), Map.entry("image/png","png"), Map.entry("image/webp","webp"), Map.entry("image/gif","gif"), Map.entry("image/bmp","bmp"),
    Map.entry("video/mp4","mp4"), Map.entry("video/quicktime","mov"), Map.entry("video/x-m4v","m4v"), Map.entry("video/webm","webm"),
    Map.entry("application/pdf","pdf"), Map.entry("application/msword","doc"),
    Map.entry("application/vnd.openxmlformats-officedocument.wordprocessingml.document","docx"),
    Map.entry("application/vnd.ms-excel","xls"), Map.entry("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","xlsx"),
    Map.entry("application/vnd.ms-powerpoint","ppt"), Map.entry("application/vnd.openxmlformats-officedocument.presentationml.presentation","pptx"),
    Map.entry("application/zip","zip"), Map.entry("application/x-zip-compressed","zip"),
    Map.entry("application/x-rar-compressed","rar"), Map.entry("application/vnd.rar","rar"), Map.entry("text/plain","txt"));
  public static boolean isMediaType(String t) { return "image".equals(t) || "video".equals(t) || "file".equals(t); }
  public static List<String> defaultExts(String type) {
    if ("image".equals(type)) return List.of("jpg","jpeg","png","webp","gif");
    if ("video".equals(type)) return List.of("mp4");
    return List.of("pdf","doc","docx","xls","xlsx","ppt","pptx","zip","rar","txt"); }
  public static List<String> validate(JdbcTemplate db, String schemaJson, Map<String,String> answers, ObjectMapper mapper) {
    List<String> errors = new ArrayList<>();
    JsonNode fields;
    try { fields = mapper.readTree(schemaJson).get("fields"); } catch (Exception e) { return errors; }
    if (fields == null || !fields.isArray()) return errors;
    for (JsonNode f : fields) {
      String type = f.path("type").asText(""), key = f.path("key").asText(""), label = f.path("label").asText(key);
      if (!isMediaType(type)) continue;
      String val = answers.get(key);
      List<String> urls = new ArrayList<>();
      if (val != null && !val.isBlank()) for (String u : val.split(",")) { String t = u.trim(); if (!t.isEmpty()) urls.add(t); }
      int maxCount = f.has("maxCount") && f.get("maxCount").isNumber() ? Math.max(1, Math.min(9, f.get("maxCount").asInt(1))) : 1;
      int minCount = f.has("minCount") && f.get("minCount").isNumber() ? Math.max(0, Math.min(maxCount, f.get("minCount").asInt(0))) : 0;
      int defSize = "video".equals(type) ? 20 : 10;
      int maxSizeMB = f.has("maxSizeMB") && f.get("maxSizeMB").isNumber() ? Math.max(1, Math.min(20, f.get("maxSizeMB").asInt(defSize))) : defSize;
      Set<String> exts = new LinkedHashSet<>();
      if (f.has("acceptExts") && f.get("acceptExts").isArray() && f.get("acceptExts").size() > 0) {
        for (JsonNode e : f.get("acceptExts")) { String x = e.asText("").trim().toLowerCase().replace(".", ""); if (!x.isEmpty()) exts.add(x); }
      } else exts.addAll(defaultExts(type));
      if (urls.size() > maxCount) errors.add(label + ": 最多上传 " + maxCount + " 个文件（当前 " + urls.size() + " 个）");
      if (urls.size() < minCount) errors.add(label + ": 至少上传 " + minCount + " 个文件（当前 " + urls.size() + " 个）");
      for (String u : urls) {
        if (!u.startsWith("/api/c/media/item/")) { errors.add(label + ": 请通过本页面上传文件"); continue; }
        String id = u.substring("/api/c/media/item/".length());
        if (!id.matches("[a-f0-9]{32}")) { errors.add(label + ": 文件地址无效，请重新上传"); continue; }
        List<Map<String,Object>> rows = db.queryForList("SELECT mime, size FROM sys_media_item WHERE id = ?", id);
        if (rows.isEmpty()) { errors.add(label + ": 文件不存在或已失效，请重新上传"); continue; }
        String mime = String.valueOf(rows.get(0).get("mime")).toLowerCase();
        String ext = MIME_EXT.getOrDefault(mime, "");
        if (ext.isEmpty()) { errors.add(label + ": 不支持的文件类型 " + mime); continue; }
        boolean okExt = exts.contains(ext) || ("jpg".equals(ext) && exts.contains("jpeg")) || ("jpeg".equals(ext) && exts.contains("jpg"));
        if (!okExt) { errors.add(label + ": 仅允许上传 " + String.join("/", exts) + " 格式（当前上传的是 " + ext + "）"); continue; }
        long size = rows.get(0).get("size") instanceof Number n ? n.longValue() : 0L;
        if (size > maxSizeMB * 1024L * 1024L) errors.add(label + ": 单个文件不能超过 " + maxSizeMB + "MB（当前 " + String.format("%.1f", size / 1024.0 / 1024.0) + "MB）");
      }
    }
    return errors; }
}
