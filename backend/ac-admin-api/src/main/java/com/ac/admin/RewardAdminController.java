package com.ac.admin;

import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.domain.HtmlSanitizer;
import com.ac.domain.NoticeMailService;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 活动奖励发放：从报名审核通过或凭证审核通过用户中发放虚拟/实物奖励；实物只填快递单号，收件信息查看写审计 */
@RestController
@RequestMapping("/api/b/rewards")
public class RewardAdminController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final NoticeMailService mail;
  private final AuditWriter audit;
  public RewardAdminController(JdbcTemplate db, CipherProvider cipher, NoticeMailService mail, AuditWriter audit) { this.db = db; this.cipher = cipher; this.mail = mail; this.audit = audit; }

  private static String dec(CipherProvider c, Object enc, String ctx) { if (enc == null) return ""; try { return new String(c.open(String.valueOf(enc), ctx), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }
  private static String s(Object o) { return o == null ? "" : String.valueOf(o); }
  private static String esc(String x) { return x == null ? "" : x.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;"); }
  private static String iso(Object o) { return o instanceof Timestamp t ? t.toInstant().toString() : ""; }

  private Map<String,Object> actOf(long id) {
    List<Map<String,Object>> rs = db.queryForList("SELECT id, code, title, reward_enabled, reward_type, reward_name FROM act_activity WHERE id = ? AND deleted = 0", id);
    return rs.isEmpty() ? null : rs.get(0); }

  @GetMapping("/candidates")
  @Requires("activity:read")
  public ApiResponse<Object> candidates(@RequestParam Long activityId, @RequestParam(defaultValue = "REG_APPROVED") String source) {
    Map<String,Object> act = actOf(activityId);
    if (act == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    if (((Number) act.getOrDefault("reward_enabled", 0)).intValue() != 1) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该活动未开启「在本系统发放奖励」");
    String src = "VOUCHER_APPROVED".equals(source) ? "VOUCHER_APPROVED" : "REG_APPROVED";
    String sql = "REG_APPROVED".equals(src)
      ? "SELECT DISTINCT ON (r.user_id) r.id AS reg_id, r.user_id, r.contact_name_enc, r.contact_phone_enc, u.nickname, u.email_enc, g.id AS grant_id, g.status AS g_status, g.tracking_no, g.email_sent_at " +
        "FROM reg_registration r JOIN c_user u ON u.id = r.user_id LEFT JOIN reward_grant g ON g.activity_id = r.activity_id AND g.user_id = r.user_id WHERE r.activity_id = ? AND r.deleted = 0 AND r.status = 'APPROVED' ORDER BY r.user_id, r.updated_at DESC"
      : "SELECT DISTINCT ON (r.user_id) r.id AS reg_id, r.user_id, r.contact_name_enc, r.contact_phone_enc, u.nickname, u.email_enc, g.id AS grant_id, g.status AS g_status, g.tracking_no, g.email_sent_at " +
        "FROM voucher_submission v JOIN reg_registration r ON r.id = v.registration_id JOIN c_user u ON u.id = r.user_id LEFT JOIN reward_grant g ON g.activity_id = r.activity_id AND g.user_id = r.user_id WHERE v.activity_id = ? AND v.status = 'APPROVED' ORDER BY r.user_id, v.updated_at DESC";
    List<Map<String,Object>> list = new ArrayList<>();
    for (Map<String,Object> r : db.queryForList(sql, activityId)) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("userId", String.valueOf(r.get("user_id")));
      m.put("regId", String.valueOf(r.get("reg_id")));
      String nick = r.get("nickname") == null ? "" : String.valueOf(r.get("nickname")).trim();
      String contactName = dec(cipher, r.get("contact_name_enc"), "reg.name");
      m.put("name", !nick.isEmpty() ? nick : (contactName.isEmpty() ? "用户" : Masking.name(contactName)));
      String ph = dec(cipher, r.get("contact_phone_enc"), "reg.phone");
      m.put("phone", ph.isEmpty() ? "" : Masking.phone(ph));
      String em = dec(cipher, r.get("email_enc"), "user.email");
      m.put("hasEmail", !em.isBlank()); m.put("emailMasked", em.isBlank() ? "" : NoticeMailService.maskEmail(em));
      long regId = ((Number) r.get("reg_id")).longValue();
      List<Map<String,Object>> sh = db.queryForList("SELECT province, city, district, postal_code, receiver_enc FROM reg_shipping_info WHERE registration_id = ?", regId);
      m.put("hasShipping", !sh.isEmpty());
      if (!sh.isEmpty()) {
        Map<String,Object> row = sh.get(0);
        String rn = dec(cipher, row.get("receiver_enc"), "reg.shipping.receiver");
        m.put("shippingBrief", s(row.get("province")) + " " + s(row.get("city")) + " " + s(row.get("district")) + " " + s(row.get("postal_code")) + " · 收件人 " + (rn.isEmpty() ? "—" : Masking.name(rn)));
      } else m.put("shippingBrief", "");
      boolean granted = r.get("grant_id") != null;
      m.put("granted", granted);
      m.put("gStatus", r.get("g_status"));
      m.put("trackingNo", r.get("tracking_no") == null ? "" : String.valueOf(r.get("tracking_no")));
      m.put("emailed", r.get("email_sent_at") != null);
      list.add(m);
    }
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("activityId", String.valueOf(activityId)); out.put("source", src);
    out.put("rewardType", s(act.get("reward_type"))); out.put("rewardName", s(act.get("reward_name")));
    out.put("candidates", list);
    return ApiResponse.ok(out); }

  @GetMapping("/list")
  @Requires("activity:read")
  public ApiResponse<Object> list(@RequestParam Long activityId) {
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : db.queryForList("SELECT g.*, u.nickname, u.email_enc FROM reward_grant g LEFT JOIN c_user u ON u.id = g.user_id WHERE g.activity_id = ? ORDER BY g.created_at DESC LIMIT 500", activityId)) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", String.valueOf(r.get("id"))); m.put("userId", String.valueOf(r.get("user_id")));
      String nick = r.get("nickname") == null ? "" : String.valueOf(r.get("nickname")).trim();
      m.put("userName", nick.isEmpty() ? "用户" : nick);
      String em = dec(cipher, r.get("email_enc"), "user.email");
      m.put("emailMasked", em.isBlank() ? "未绑定邮箱" : NoticeMailService.maskEmail(em));
      m.put("source", r.get("source")); m.put("rewardType", r.get("reward_type")); m.put("rewardName", r.get("reward_name"));
      m.put("trackingNo", s(r.get("tracking_no"))); m.put("status", r.get("status")); m.put("code", s(r.get("code")));
      m.put("emailed", r.get("email_sent_at") != null); m.put("createdAt", iso(r.get("created_at"))); m.put("shippedAt", iso(r.get("shipped_at")));
      out.add(m);
    }
    return ApiResponse.ok(out); }

  private Long eligibleRegId(long activityId, long uid, String src) {
    if ("VOUCHER_APPROVED".equals(src)) {
      List<Long> rs = db.queryForList("SELECT r.id FROM voucher_submission v JOIN reg_registration r ON r.id = v.registration_id WHERE v.activity_id = ? AND r.user_id = ? AND v.status = 'APPROVED' ORDER BY v.updated_at DESC LIMIT 1", Long.class, activityId, uid);
      return rs.isEmpty() ? null : rs.get(0); }
    List<Long> rs = db.queryForList("SELECT id FROM reg_registration WHERE activity_id = ? AND user_id = ? AND deleted = 0 AND status = 'APPROVED' ORDER BY updated_at DESC LIMIT 1", Long.class, activityId, uid);
    return rs.isEmpty() ? null : rs.get(0); }

  private boolean alreadyGranted(long aid, long uid) {
    Long c = db.queryForObject("SELECT count(*) FROM reward_grant WHERE activity_id = ? AND user_id = ?", Long.class, aid, uid);
    return c != null && c > 0; }

  private List<String> parseCodes(Map<String,Object> body) {
    List<String> out = new ArrayList<>();
    Object o = body.get("codes");
    if (o instanceof List<?> l) { for (Object x : l) { String s = String.valueOf(x).trim(); if (!s.isEmpty()) out.add(s); } return out; }
    String text = body.get("codesText") == null ? "" : String.valueOf(body.get("codesText"));
    for (String line : text.split("\\r?\\n")) { String s = line.trim(); if (!s.isEmpty()) out.add(s); }
    return out; }

  @PostMapping("/grant")
  @Requires("activity:update")
  public ApiResponse<Object> grant(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    long aid; try { aid = Long.parseLong(String.valueOf(body.get("activityId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先选择活动"); }
    Map<String,Object> act = actOf(aid);
    if (act == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    if (((Number) act.getOrDefault("reward_enabled", 0)).intValue() != 1) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该活动未开启「在本系统发放奖励」");
    String src = "VOUCHER_APPROVED".equals(String.valueOf(body.get("source"))) ? "VOUCHER_APPROVED" : "REG_APPROVED";
    String type = "PHYSICAL".equals(String.valueOf(act.get("reward_type"))) ? "PHYSICAL" : "VIRTUAL";
    String name = s(act.get("reward_name"));
    Set<Long> selected = new LinkedHashSet<>();
    if (body.get("userIds") instanceof List<?> l) for (Object x : l) { try { selected.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignored) {} }
    if (selected.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先勾选要发放奖励的用户");

    String tpl = body.get("contentTemplate") == null ? "" : String.valueOf(body.get("contentTemplate")).trim();
    String safeTpl = tpl.isEmpty() ? "" : HtmlSanitizer.clean(tpl);
    List<String> codes = parseCodes(body);
    boolean hasPh = type.equals("VIRTUAL") && safeTpl.contains("{{code}}");
    if ("VIRTUAL".equals(type) && (safeTpl == null || safeTpl.isBlank())) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请使用富文本填写虚拟奖励内容");

    List<Long> todo = new ArrayList<>(); List<Long> regIds = new ArrayList<>();
    int skippedAlready = 0, notEligible = 0;
    for (Long uid : selected) {
      Long regId = eligibleRegId(aid, uid, src);
      if (regId == null) { notEligible++; continue; }
      if (alreadyGranted(aid, uid)) { skippedAlready++; continue; }
      todo.add(uid); regIds.add(regId);
    }
    if (todo.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "所选用户均已发放过奖励或不再符合条件（可在下方已发放列表中重发通知）");
    if ("VIRTUAL".equals(type) && hasPh) {
      if (codes.size() != todo.size()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "本次可发放 " + todo.size() + " 人（已自动跳过不符合/已发放 " + (skippedAlready + notEligible) + " 人），需粘贴 " + todo.size() + " 个兑换码（每行一个，按勾选顺序对应）");
    }
    if ("VIRTUAL".equals(type) && !hasPh && !codes.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "模板中未包含 {{code}} 占位符，不需要填写一人一码（如需一人一码请在富文本中加入 {{code}}）");

    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long operator = Long.parseLong(p.userId());
    int granted = 0, noShipping = 0, emailsSent = 0, noEmail = 0;
    List<Long> newGrantIds = new ArrayList<>();
    for (int i = 0; i < todo.size(); i++) {
      long uid = todo.get(i), regId = regIds.get(i);
      String gContent = "", gContentTpl = "", code = "", status = "GRANTED";
      if ("VIRTUAL".equals(type)) {
        if (hasPh) { code = codes.get(i); String escCode = code.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;"); gContent = HtmlSanitizer.clean(safeTpl.replace("{{code}}", escCode)); }
        else gContent = safeTpl;
        gContentTpl = safeTpl;
      } else {
        Long shc = db.queryForObject("SELECT count(*) FROM reg_shipping_info WHERE registration_id = ?", Long.class, regId);
        if (shc == null || shc == 0) { noShipping++; continue; }
        status = "PENDING_SHIP";
      }
      try {
        long gid = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        db.update("INSERT INTO reward_grant(id, activity_id, user_id, registration_id, source, reward_type, reward_name, content_template, content_html, code, tracking_no, status, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
            gid, aid, uid, regId, src, type, name, gContentTpl, gContent, code, "", status, operator);
        granted++; newGrantIds.add(gid);
      } catch (Exception e) { skippedAlready++; }
    }
    for (Long gid : newGrantIds) {
      NoticeMailService.SendOutcome o = sendGrantEmail(gid, NoticeRequestSupport.baseUrl(mail, req));
      if (o != null && o.ok && !o.skipped) emailsSent++;
    }
    if (granted > 0) {
      List<Long> noMailUsers = new ArrayList<>();
      for (long gid : newGrantIds) { Long c = db.queryForObject("SELECT count(*) FROM reward_grant WHERE id = ? AND email_sent_at IS NOT NULL", Long.class, gid); if (c == null || c == 0) noMailUsers.add(gid); }
      noEmail = noMailUsers.size();
    }
    audit.write(operator, p.role(), "reward:grant", "activity", String.valueOf(aid), 0, req.getRemoteAddr(), null, "{\"type\":\"" + type + "\",\"granted\":" + granted + ",\"noShipping\":" + noShipping + "}");
    String msg = "已发放 " + granted + " 人奖励" + (emailsSent > 0 ? "，邮件通知成功/模拟 " + emailsSent + " 人" : "") + (noEmail > 0 ? "（其中 " + noEmail + " 条邮件未发送：未绑定邮箱或通道未启用/失败）" : "") + (skippedAlready > 0 ? "，跳过已发放/冲突 " + skippedAlready + " 人" : "") + (notEligible > 0 ? "，跳过不符合资格 " + notEligible + " 人" : "") + (noShipping > 0 ? "，跳过无收件信息 " + noShipping + " 人" : "");
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("granted", granted); out.put("skippedAlready", skippedAlready); out.put("noShipping", noShipping); out.put("emailsSent", emailsSent); out.put("noEmail", noEmail); out.put("message", msg);
    return ApiResponse.ok(out); }

  private NoticeMailService.SendOutcome sendGrantEmail(long gid, String base) {
    List<Map<String,Object>> rs = db.queryForList("SELECT g.id, g.user_id, g.reward_type, g.reward_name, g.content_html, g.tracking_no, a.title AS atitle, a.code AS acode FROM reward_grant g JOIN act_activity a ON a.id = g.activity_id WHERE g.id = ?", gid);
    if (rs.isEmpty()) return null;
    Map<String,Object> g = rs.get(0);
    long uid = ((Number) g.get("user_id")).longValue();
    String email = mail.userEmail(uid);
    Map<String,String> vars = mail.baseVars(base);
    vars.put("user_name", mail.userName(uid, "用户"));
    vars.put("activity_title", s(g.get("atitle")));
    vars.put("activity_url", base + "/#activity=" + s(g.get("acode")));
    vars.put("reward_name", s(g.get("reward_name")));
    boolean phys = "PHYSICAL".equals(String.valueOf(g.get("reward_type")));
    vars.put("reward_type", phys ? "实物奖励" : "虚拟奖励");
    vars.put("tracking_no", s(g.get("tracking_no")));
    vars.put("reward_url", base + "/#myrewards");
    if (phys) {
      String tr = s(g.get("tracking_no"));
      vars.put("reward_body", tr.isEmpty() ? "<p style=\"margin:0\">您已获得实物奖励，管理员将尽快发货；发货后可在「我的奖励」中查看快递单号。</p>" : "<p style=\"margin:0 0 8px;\">您的实物奖励已发货，快递单号：</p><p style=\"margin:0;font-size:18px;\"><strong>" + esc(tr) + "</strong></p><p style=\"margin:8px 0 0;font-size:13px;color:#6B7280;\">可在「我的奖励」中随时查看与复制单号。</p>");
    } else {
      String content = s(g.get("content_html"));
      vars.put("reward_body", content.isEmpty() ? "<p style=\"margin:0\">请登录平台在「我的奖励」中查看您的奖励。</p>" : content);
    }
    NoticeMailService.SendOutcome o = mail.sendMail("REWARD", email, vars, "reward:" + gid + ":" + System.currentTimeMillis(), null, false);
    if (o != null && o.ok && !o.skipped) try { db.update("UPDATE reward_grant SET email_sent_at = now(), updated_at = now() WHERE id = ?", gid); } catch (Exception ignored) {}
    return o; }

  @PostMapping("/tracking")
  @Requires("activity:update")
  public ApiResponse<Object> tracking(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    long gid; try { gid = Long.parseLong(String.valueOf(body.get("grantId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "发放记录 ID 非法"); }
    List<Map<String,Object>> rs = db.queryForList("SELECT id, reward_type FROM reward_grant WHERE id = ?", gid);
    if (rs.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "发放记录不存在");
    if (!"PHYSICAL".equals(String.valueOf(rs.get(0).get("reward_type")))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅实物奖励可填写快递单号");
    String tr = body.get("trackingNo") == null ? "" : String.valueOf(body.get("trackingNo")).trim();
    if (tr.isEmpty() || tr.length() > 128) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入快递单号（1-128 字）");
    db.update("UPDATE reward_grant SET tracking_no = ?, status = 'SHIPPED', shipped_at = COALESCE(shipped_at, now()), updated_at = now() WHERE id = ?", tr, gid);
    NoticeMailService.SendOutcome eo = sendGrantEmail(gid, NoticeRequestSupport.baseUrl(mail, req));
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reward:tracking", "reward_grant", String.valueOf(gid), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("status", "SHIPPED", "emailed", eo != null && eo.ok, "message", "已保存快递单号" + (eo != null && eo.ok ? "并已发送发货邮件通知" : ""))); }

  @PostMapping("/notify")
  @Requires("activity:update")
  public ApiResponse<Object> notifyOne(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    long gid; try { gid = Long.parseLong(String.valueOf(body.get("grantId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "发放记录 ID 非法"); }
    NoticeMailService.SendOutcome eo = sendGrantEmail(gid, NoticeRequestSupport.baseUrl(mail, req));
    if (eo == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "发放记录不存在");
    if (!eo.ok || eo.skipped) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮件未发送：" + (eo.error == null ? "用户未绑定邮箱或邮件通道未开启" : eo.error));
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reward:notify-resend", "reward_grant", String.valueOf(gid), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("sent", true, "message", "奖励通知邮件已重新发送" + (eo.mocked ? "（模拟模式）" : ""))); }

  @PostMapping("/shipping")
  @Requires("activity:update")
  @AllowPlain
  public ApiResponse<Object> shipping(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    long aid; try { aid = Long.parseLong(String.valueOf(body.get("activityId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先选择活动"); }
    List<Long> uids = new ArrayList<>();
    if (body.get("userIds") instanceof List<?> l) for (Object x : l) { try { uids.add(Long.parseLong(String.valueOf(x))); } catch (Exception ignored) {} }
    if (uids.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先勾选要查看收件信息的用户");
    if (uids.size() > 200) uids = uids.subList(0, 200);
    String in = String.join(",", Collections.nCopies(uids.size(), "?"));
    Object[] args = new Object[uids.size() + 1]; args[0] = aid; for (int i = 0; i < uids.size(); i++) args[i + 1] = uids.get(i);
    List<Map<String,Object>> rows = db.queryForList("SELECT user_id, receiver_enc, phone_enc, province, city, district, detail_enc, postal_code FROM reg_shipping_info WHERE activity_id = ? AND user_id IN (" + in + ")", args);
    List<Map<String,Object>> items = new ArrayList<>();
    for (Map<String,Object> r : rows) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("userId", String.valueOf(r.get("user_id")));
      m.put("receiver", dec(cipher, r.get("receiver_enc"), "reg.shipping.receiver"));
      m.put("phone", dec(cipher, r.get("phone_enc"), "reg.shipping.phone"));
      m.put("province", s(r.get("province"))); m.put("city", s(r.get("city"))); m.put("district", s(r.get("district")));
      m.put("address", s(r.get("province")) + s(r.get("city")) + s(r.get("district")) + dec(cipher, r.get("detail_enc"), "reg.shipping.detail"));
      m.put("postalCode", s(r.get("postal_code")));
      items.add(m);
    }
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "reward:shipping-reveal", "activity", String.valueOf(aid), 0, req.getRemoteAddr(), null, "{\"count\":" + items.size() + "}");
    return ApiResponse.ok(Map.of("items", items, "auditRecorded", true)); }
}
