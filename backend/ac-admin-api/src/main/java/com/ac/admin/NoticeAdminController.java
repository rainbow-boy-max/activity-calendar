package com.ac.admin;

import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.domain.EmailTemplates;
import com.ac.domain.NoticeMailService;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 公告类通知手动发送：新活动上线 / 名额补充 / 活动结束（及活动开始补发）——先预览收件人与邮件效果，再发送并记录 */
@RestController
@RequestMapping("/api/b/notices")
public class NoticeAdminController {
  private static final Set<String> SCENES = Set.of("NEW_ACTIVITY", "QUOTA_ADDED", "ACTIVITY_END", "ACTIVITY_START");
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final NoticeMailService mail;
  private final AuditWriter audit;
  public NoticeAdminController(JdbcTemplate db, CipherProvider cipher, NoticeMailService mail, AuditWriter audit) { this.db = db; this.cipher = cipher; this.mail = mail; this.audit = audit; }

  private static class Recipient { long userId; String name; String email; }

  private List<Recipient> resolve(String scene, Long activityId, String audience, List<Long> userIds) {
    List<Recipient> out = new ArrayList<>();
    String aud = audience == null ? "" : audience.trim().toUpperCase(Locale.ROOT);
    if ("SELECTED".equals(aud)) {
      for (Long uid : (userIds == null ? List.<Long>of() : userIds)) {
        List<Map<String,Object>> rs = db.queryForList("SELECT id, nickname, email_enc, status FROM c_user WHERE id = ?", uid);
        if (rs.isEmpty()) continue;
        Map<String,Object> u = rs.get(0);
        if (u.get("status") != null && ((Number) u.get("status")).intValue() != 1) continue;
        Recipient r = new Recipient(); r.userId = uid;
        r.name = u.get("nickname") != null && !String.valueOf(u.get("nickname")).isBlank() ? String.valueOf(u.get("nickname")).trim() : "用户";
        r.email = u.get("email_enc") == null ? "" : new String(cipher.open(String.valueOf(u.get("email_enc")), "user.email"), StandardCharsets.UTF_8).trim();
        out.add(r);
      }
      return out; }
    boolean cancelled = "ACTIVITY_CANCELLED".equals(aud);
    String sql = "SELECT DISTINCT ON (r.user_id) r.user_id, r.contact_name_enc, u.nickname, u.email_enc FROM reg_registration r JOIN c_user u ON u.id = r.user_id WHERE r.activity_id = ? AND r.deleted = 0 AND r.user_id IS NOT NULL AND " +
        (cancelled ? "r.status IN ('CANCELLED','REJECTED')" : "r.status NOT IN ('CANCELLED','REJECTED')") + " ORDER BY r.user_id, r.updated_at DESC";
    for (Map<String,Object> row : db.queryForList(sql, activityId)) {
      try {
        long uid = ((Number) row.get("user_id")).longValue();
        Recipient r = new Recipient(); r.userId = uid;
        r.name = mail.userName(uid, mail.decryptContactName(row.get("contact_name_enc")));
        r.email = row.get("email_enc") == null ? "" : new String(cipher.open(String.valueOf(row.get("email_enc")), "user.email"), StandardCharsets.UTF_8).trim();
        out.add(r);
      } catch (Exception ignored) {}
    }
    return out; }

  private Map<String,Object> activity(long id) {
    List<Map<String,Object>> rows = db.queryForList("SELECT id, code, title, summary, category, location, start_at, end_at, reg_end_at, quota_total, quota_used, reward_enabled, reward_type, reward_name, status FROM act_activity WHERE id = ? AND deleted = 0", id);
    return rows.isEmpty() ? null : rows.get(0); }

  private Map<String,String> varsOf(Map<String,Object> act, Recipient r, String base) {
    Map<String,String> vars = mail.baseVars(base);
    vars.put("user_name", r == null ? "用户" : r.name);
    vars.put("activity_title", act.get("title") == null ? "活动" : String.valueOf(act.get("title")));
    vars.put("activity_url", base + "/#activity=" + (act.get("code") == null ? "" : act.get("code")));
    vars.put("summary", act.get("summary") == null ? "" : String.valueOf(act.get("summary")));
    vars.put("category", act.get("category") == null ? "" : String.valueOf(act.get("category")));
    vars.put("location", act.get("location") == null ? "" : String.valueOf(act.get("location")));
    vars.put("start_time", mail.fmtTime(act.get("start_at")));
    vars.put("end_time", mail.fmtTime(act.get("end_at")));
    vars.put("reg_end_time", act.get("reg_end_at") == null ? "活动结束前" : mail.fmtTime(act.get("reg_end_at")));
    int total = act.get("quota_total") == null ? 0 : ((Number) act.get("quota_total")).intValue();
    int used = act.get("quota_used") == null ? 0 : ((Number) act.get("quota_used")).intValue();
    vars.put("quota_total", String.valueOf(total));
    vars.put("quota_left", String.valueOf(Math.max(0, total - used)));
    vars.put("reward_name", act.get("reward_name") == null ? "" : String.valueOf(act.get("reward_name")));
    vars.put("time", mail.nowTime());
    return vars; }

  private ApiResponse<Object> validate(Map<String,Object> body, boolean sending) {
    String scene = body.get("scene") == null ? "" : String.valueOf(body.get("scene")).trim();
    if (!SCENES.contains(scene)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅支持公告类通知场景（新活动/名额补充/活动结束/活动开始）");
    if (body.get("activityId") == null || String.valueOf(body.get("activityId")).isBlank()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先选择活动");
    return null; }

  private List<Long> longIds(Object raw) {
    List<Long> out = new ArrayList<>();
    if (raw instanceof List<?> l) for (Object x : l) { try { out.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignored) {} }
    return out; }

  @PostMapping("/preview")
  @Requires("activity:read")
  public ApiResponse<Object> preview(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    ApiResponse<Object> bad = validate(body, false); if (bad != null) return bad;
    String scene = String.valueOf(body.get("scene")).trim();
    long aid = Long.parseLong(String.valueOf(body.get("activityId")));
    Map<String,Object> act = activity(aid); if (act == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在或已删除");
    String aud = body.get("audience") == null ? ("NEW_ACTIVITY".equals(scene) ? "SELECTED" : "ACTIVITY_VALID") : String.valueOf(body.get("audience")).trim();
    if ("NEW_ACTIVITY".equals(scene) && !"SELECTED".equals(aud)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "新活动通知需手动选择收件人");
    if (!Set.of("SELECTED", "ACTIVITY_VALID", "ACTIVITY_CANCELLED").contains(aud)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "不支持的收件人范围");
    if ("ACTIVITY_CANCELLED".equals(aud) && !"QUOTA_ADDED".equals(scene)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅名额补充通知可选择曾取消/被驳回用户");
    List<Recipient> recs = resolve(scene, aid, aud, longIds(body.get("userIds")));
    if (recs.size() > 500) recs = recs.subList(0, 500);
    int withEmail = 0; List<Map<String,Object>> list = new ArrayList<>();
    for (Recipient r : recs) {
      boolean has = r.email != null && !r.email.isBlank(); if (has) withEmail++;
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("userId", String.valueOf(r.userId)); m.put("name", r.name); m.put("hasEmail", has); m.put("emailMasked", has ? NoticeMailService.maskEmail(r.email) : "");
      list.add(m);
    }
    String base = NoticeRequestSupport.baseUrl(mail, req);
    Recipient first = recs.isEmpty() ? null : recs.get(0);
    Map<String,String> vars = varsOf(act, first, base);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("scene", scene); out.put("activityId", String.valueOf(aid)); out.put("activityTitle", act.get("title"));
    out.put("audience", aud); out.put("total", recs.size()); out.put("withEmail", withEmail); out.put("noEmail", recs.size() - withEmail);
    out.put("recipients", list);
    out.put("subject", mail.renderSubject(scene, vars));
    out.put("html", mail.renderCardHtml(scene, vars));
    return ApiResponse.ok(out); }

  @PostMapping("/send")
  @Requires("activity:update")
  public ApiResponse<Object> send(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    ApiResponse<Object> bad = validate(body, true); if (bad != null) return bad;
    String scene = String.valueOf(body.get("scene")).trim();
    long aid = Long.parseLong(String.valueOf(body.get("activityId")));
    Map<String,Object> act = activity(aid); if (act == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在或已删除");
    String aud = body.get("audience") == null ? ("NEW_ACTIVITY".equals(scene) ? "SELECTED" : "ACTIVITY_VALID") : String.valueOf(body.get("audience")).trim();
    if ("NEW_ACTIVITY".equals(scene) && !"SELECTED".equals(aud)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "新活动通知需手动选择收件人");
    if (!Set.of("SELECTED", "ACTIVITY_VALID", "ACTIVITY_CANCELLED").contains(aud)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "不支持的收件人范围");
    if ("ACTIVITY_CANCELLED".equals(aud) && !"QUOTA_ADDED".equals(scene)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅名额补充通知可选择曾取消/被驳回用户");
    List<Recipient> recs = resolve(scene, aid, aud, longIds(body.get("userIds")));
    if (recs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "没有找到可通知的收件人");
    if (recs.size() > 500) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "单次最多发送 500 人");
    String base = NoticeRequestSupport.baseUrl(mail, req), batchKey = "manual:" + scene + ":" + aid + ":" + System.currentTimeMillis();
    int sent = 0, mocked = 0, failed = 0, skipped = 0, noEmail = 0;
    for (Recipient r : recs) {
      if (r.email == null || r.email.isBlank()) { noEmail++; continue; }
      NoticeMailService.SendOutcome o = mail.sendMail(scene, r.email, varsOf(act, r, base), batchKey, aid, false);
      if (o.ok && !o.skipped) { sent++; if (o.mocked) mocked++; } else if (o.skipped) skipped++; else failed++;
    }
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "notice:manual-send", "activity", String.valueOf(aid), 0, req.getRemoteAddr(), null, "{\"scene\":\"" + scene + "\",\"total\":" + recs.size() + ",\"sent\":" + sent + ",\"failed\":" + failed + "}");
    String msg = "已处理 " + recs.size() + " 人：成功发送 " + sent + " 人" + (mocked > 0 ? "（模拟模式 " + mocked + "）" : "") + (failed > 0 ? "，失败 " + failed + " 人" : "") + (noEmail > 0 ? "，未绑定邮箱跳过 " + noEmail + " 人" : "") + (skipped > 0 ? "，通道未启用跳过 " + skipped + " 人" : "");
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("total", recs.size()); out.put("sent", sent); out.put("mocked", mocked); out.put("failed", failed); out.put("noEmail", noEmail); out.put("skipped", skipped); out.put("message", msg);
    return ApiResponse.ok(out); }
}
