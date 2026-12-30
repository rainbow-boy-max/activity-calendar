package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 活动凭证收集管理与审核 */
@RestController
@RequestMapping("/api/b/vouchers")
public class VoucherAdminController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final AuditWriter audit;
  private final ObjectMapper mapper = new ObjectMapper();
  public VoucherAdminController(JdbcTemplate db, CipherProvider cipher, AuditWriter audit) { this.db = db; this.cipher = cipher; this.audit = audit; }

  @GetMapping("")
  @Requires("activity:read")
  public ApiResponse<Object> list(@RequestParam(required = false) Long activityId, @RequestParam(required = false) String status,
      @RequestParam(defaultValue = "false") boolean includeDeleted) {
    String sql = "SELECT v.id, v.activity_id, a.title AS activity_title, a.deleted AS activity_deleted, a.voucher_form_id, v.registration_id, v.data_enc, v.status, v.review_note, v.created_at, v.updated_at, v.edit_count " +
      "FROM voucher_submission v JOIN act_activity a ON a.id = v.activity_id WHERE (?::bigint IS NULL OR v.activity_id = ?::bigint) AND (?::varchar IS NULL OR v.status = ?::varchar)" +
      (includeDeleted ? "" : " AND (COALESCE(a.deleted, 1) = 0 OR ?::bigint IS NOT NULL)") + " ORDER BY v.updated_at DESC LIMIT 300";
    List<Map<String,Object>> rows = includeDeleted
      ? db.queryForList(sql, activityId, activityId, status, status)
      : db.queryForList(sql, activityId, activityId, status, status, activityId);
    List<Map<String,Object>> out = new ArrayList<>();
    Map<String, String> mimeCache = new HashMap<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>(r);
      m.remove("data_enc");
      try { m.put("data", mapper.readValue(new String(cipher.open((String) r.get("data_enc"), "voucher.data"), StandardCharsets.UTF_8), Map.class)); }
      catch (Exception e) { m.put("data", Map.of()); }
      Map<String,String> labels = new LinkedHashMap<>(); Map<String,String> types = new LinkedHashMap<>();
      try {
        Object vf = r.get("voucher_form_id");
        if (vf != null) {
          List<String> schs = db.queryForList("SELECT schema::text FROM form_lib WHERE id = ?", String.class, ((Number) vf).longValue());
          if (!schs.isEmpty()) for (JsonNode f : mapper.readTree(schs.get(0)).get("fields")) {
            String k = f.path("key").asText(); labels.put(k, f.path("label").asText(k)); types.put(k, f.path("type").asText()); } }
      } catch (Exception ignored) {}
      Map<String,String> mediaTypes = new LinkedHashMap<>();
      Object dObj = m.get("data");
      if (dObj instanceof Map<?,?> dm) for (Object val : dm.values()) {
        if (val != null) for (String part : String.valueOf(val).split(",")) {
          String u = part.trim(); if (!u.startsWith("/api/c/media/item/")) continue;
          String kind = kindOfMedia(u, mimeCache); if (kind != null) mediaTypes.put(u, kind);
        } }
      if (dObj instanceof Map<?,?> dm0) for (Object kk : dm0.keySet()) { String ks = String.valueOf(kk); if (!labels.containsKey(ks)) labels.put(ks, defaultVoucherLabel(ks)); }
      m.put("fieldLabels", labels); m.put("fieldTypes", types); m.put("mediaTypes", mediaTypes);
      out.add(m); }
    return ApiResponse.ok(out); }

  /** 表单被删除后的兜底中文标题（历史凭证数据仍可读） */
  private static String defaultVoucherLabel(String key) {
    if (key == null) return "";
    if (key.equals("v_desc") || key.equals("v_text") || key.startsWith("v_desc_")) return "凭证文字说明";
    if (key.equals("v_image") || key.startsWith("v_image_")) return "凭证图片";
    if (key.equals("v_video") || key.startsWith("v_video_")) return "凭证视频";
    if (key.equals("v_file") || key.startsWith("v_file_")) return "凭证附件";
    return key; }

  /** 按媒体库 MIME 判断实际类型（本地媒体地址无扩展名，不能靠 URL 后缀判断图片） */
  private String kindOfMedia(String url, Map<String,String> cache) {
    String id = url.substring("/api/c/media/item/".length()).trim();
    String mime = cache.get(id);
    if (mime == null) {
      try { List<String> ms = db.queryForList("SELECT mime FROM sys_media_item WHERE id = ? LIMIT 1", String.class, id); mime = ms.isEmpty() || ms.get(0) == null ? "" : ms.get(0).toLowerCase(); }
      catch (Exception e) { mime = ""; }
      cache.put(id, mime);
    }
    if (mime.startsWith("image/")) return "image";
    if (mime.startsWith("video/")) return "video";
    if (mime.isEmpty()) return null;
    return "file";
  }

  @PostMapping("/review-batch")
  @Requires("activity:update")
  public ApiResponse<Object> reviewBatch(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    boolean approve = Boolean.TRUE.equals(body.get("approve"));
    String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
    if (!approve && reason.isEmpty()) reason = "凭证材料不符合要求，请修改后重新提交";
    List<Long> ids = new ArrayList<>();
    Object raw = body.get("ids");
    if (raw instanceof List<?> l) for (Object x : l) { try { ids.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignored) {} }
    if (ids.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先勾选要审核的凭证记录");
    if (ids.size() > 200) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "一次最多批量审核 200 条");
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    String target = approve ? "APPROVED" : "REJECTED";
    int updated = 0;
    for (Long id : ids) {
      List<Map<String,Object>> cur = db.queryForList("SELECT id, status FROM voucher_submission WHERE id = ?", id);
      if (cur.isEmpty()) continue;
      if (target.equals(String.valueOf(cur.get(0).get("status")))) continue;
      db.update("UPDATE voucher_submission SET status = ?, review_note = ?, reviewed_by = ?, reviewed_at = now(), updated_at = now() WHERE id = ?",
          target, approve ? "" : reason, uid, id);
      updated += 1;
      audit.write(uid, p.role(), "voucher:review", "voucher", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    }
    return ApiResponse.ok(Map.of("updated", updated, "selected", ids.size(), "status", target));
  }

  @PostMapping("/{id}/review")
  @Requires("activity:update")
  public ApiResponse<Object> review(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    boolean approve = Boolean.TRUE.equals(body.get("approve"));
    String reason = body.get("reason") == null ? "" : String.valueOf(body.get("reason")).trim();
    if (!approve && reason.isEmpty()) reason = "凭证材料不符合要求，请修改后重新提交";
    List<Map<String,Object>> cur = db.queryForList("SELECT id FROM voucher_submission WHERE id = ?", id);
    if (cur.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "凭证记录不存在");
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    db.update("UPDATE voucher_submission SET status = ?, review_note = ?, reviewed_by = ?, reviewed_at = now(), updated_at = now() WHERE id = ?",
        approve ? "APPROVED" : "REJECTED", reason, uid, id);
    audit.write(uid, p.role(), "voucher:review", "voucher", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("status", approve ? "APPROVED" : "REJECTED")); }
}
