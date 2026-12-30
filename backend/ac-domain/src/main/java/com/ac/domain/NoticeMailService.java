package com.ac.domain;

import com.ac.crypto.CipherProvider;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 业务通知邮件发送服务：读取 msg_template + 站点信息 → 渲染精美模板 → SMTP 发送 → 写入 notify_send_log（支持去重 / 模拟发送） */
@Component
public class NoticeMailService {
  private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Shanghai"));
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final String publicBase;
  public NoticeMailService(JdbcTemplate db, CipherProvider cipher, @Value("${ac.admin.allowed-origin:}") String publicBase) { this.db = db; this.cipher = cipher; this.publicBase = publicBase == null ? "" : publicBase.trim(); }

  public static class SendOutcome {
    public boolean ok, mocked, skipped, deduped; public String error;
  }

  public String getPublicBase() { return publicBase; }

  public String baseUrl(String origin, String referer) {
    if (origin != null && origin.startsWith("http")) return trimSlash(origin);
    if (referer != null) { try { URI u = URI.create(referer); if (u.getScheme() != null && u.getAuthority() != null) return u.getScheme() + "://" + u.getAuthority(); } catch (Exception ignored) {} }
    return trimSlash(publicBase);
  }
  private static String trimSlash(String s) { return s == null ? "" : s.replaceAll("/+$", ""); }

  public Map<String,String> baseVars(String baseUrl) {
    Map<String,String> m = new LinkedHashMap<>();
    String name = "活动中心", tagline = "发现值得参与的活动", footer = "";
    try {
      List<Map<String,Object>> rows = db.queryForList("SELECT site_name, tagline, footer_text FROM sys_site_info WHERE id = 1");
      if (!rows.isEmpty()) {
        Map<String,Object> r = rows.get(0);
        if (r.get("site_name") != null && !String.valueOf(r.get("site_name")).isBlank()) name = String.valueOf(r.get("site_name"));
        if (r.get("tagline") != null) tagline = String.valueOf(r.get("tagline"));
        if (r.get("footer_text") != null) footer = String.valueOf(r.get("footer_text"));
      }
    } catch (Exception ignored) {}
    m.put("site_name", name); m.put("tagline", tagline); m.put("footer_text", footer); m.put("site_url", baseUrl == null ? "" : baseUrl);
    return m; }

  public String userEmail(long userId) {
    try {
      List<String> rows = db.queryForList("SELECT email_enc FROM c_user WHERE id = ?", String.class, userId);
      if (rows.isEmpty() || rows.get(0) == null) return "";
      return new String(cipher.open(rows.get(0), "user.email"), StandardCharsets.UTF_8).trim();
    } catch (Exception e) { return ""; } }

  public String userName(long userId, String fallback) {
    try {
      List<String> rows = db.queryForList("SELECT nickname FROM c_user WHERE id = ?", String.class, userId);
      if (!rows.isEmpty() && rows.get(0) != null && !rows.get(0).isBlank()) return rows.get(0).trim();
    } catch (Exception ignored) {}
    return (fallback == null || fallback.isBlank()) ? "用户" : fallback.trim(); }

  public String decryptContactName(Object enc) {
    if (enc == null) return "";
    try { return new String(cipher.open(String.valueOf(enc), "reg.name"), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }

  public static String maskEmail(String email) {
    if (email == null || email.isBlank()) return "";
    int at = email.indexOf('@');
    if (at <= 0) return "***";
    String u = email.substring(0, at), d = email.substring(at);
    return (u.length() <= 2 ? u.substring(0, 1) + "***" : u.substring(0, 2) + "***") + d; }

  public static String sha256(String s) {
    try { MessageDigest md = MessageDigest.getInstance("SHA-256"); byte[] b = md.digest((s == null ? "" : s).getBytes(StandardCharsets.UTF_8)); StringBuilder sb = new StringBuilder(); for (byte x : b) sb.append(String.format("%02x", x)); return sb.toString(); }
    catch (Exception e) { return ""; } }

  public String fmtTime(Object o) {
    if (o == null) return "—";
    try {
      Instant i;
      if (o instanceof Timestamp t) i = t.toInstant();
      else if (o instanceof java.util.Date d) i = d.toInstant();
      else if (o instanceof Number n) i = Instant.ofEpochMilli(n.longValue());
      else { String s = String.valueOf(o).trim(); if (s.matches("\\d{10,}")) i = Instant.ofEpochMilli(Long.parseLong(s)); else i = Instant.parse(s); }
      return FMT.format(i);
    } catch (Exception e) { return String.valueOf(o); } }

  public String nowTime() { return FMT.format(Instant.now()); }

  public String[] loadTemplate(String scene) {
    try {
      List<Map<String,Object>> rows = db.queryForList("SELECT subject, content FROM msg_template WHERE scene = ? AND channel = 'EMAIL'", scene);
      if (!rows.isEmpty()) {
        String subj = rows.get(0).get("subject") == null ? "" : String.valueOf(rows.get(0).get("subject"));
        String content = rows.get(0).get("content") == null ? "" : String.valueOf(rows.get(0).get("content"));
        if (!content.isBlank()) return new String[]{subj, content}; }
    } catch (Exception ignored) {}
    return new String[]{EmailTemplates.defaultSubject(scene), EmailTemplates.defaultBody(scene)}; }

  public String renderSubject(String scene, Map<String,String> vars) { return EmailTemplates.renderSubject(loadTemplate(scene)[0], vars, scene); }
  public String renderFullHtml(String scene, Map<String,String> vars) { String[] t = loadTemplate(scene); return EmailTemplates.buildFullEmail(scene, t[0], t[1], vars); }
  public String renderCardHtml(String scene, Map<String,String> vars) { String[] t = loadTemplate(scene); return EmailTemplates.buildEmailCard(scene, t[1], vars); }

  public SendOutcome sendMail(String scene, String toEmail, Map<String,String> vars, String bizKey, Long activityId, boolean dedupe) {
    SendOutcome out = new SendOutcome();
    if (toEmail == null || toEmail.isBlank()) { out.skipped = true; out.error = "用户未绑定邮箱"; return out; }
    String email = toEmail.trim(), hash = sha256(email.toLowerCase()), mask = maskEmail(email);
    if (dedupe) {
      try { Long c = db.queryForObject("SELECT count(*) FROM notify_send_log WHERE scene = ? AND biz_key = ? AND target_hash = ? AND status IN ('SENT','MOCK')", Long.class, scene, bizKey == null ? "" : bizKey, hash);
        if (c != null && c > 0) { out.ok = true; out.deduped = true; return out; } } catch (Exception ignored) {} }
    NotifyConfig cfg;
    try { cfg = NotifyConfig.load(db, cipher); } catch (Exception e) { cfg = null; }
    if (cfg == null || !cfg.emailChannelEnabled || !cfg.smtpEnabled) {
      out.skipped = true; out.error = "邮件通道未启用或 SMTP 未配置";
      log(scene, mask, hash, activityId, bizKey, "SKIPPED", out.error);
      return out; }
    try {
      String subject = renderSubject(scene, vars), html = renderFullHtml(scene, vars);
      if (cfg.mockMode) {
        log(scene, mask, hash, activityId, bizKey, "MOCK", "模拟模式：未真实发送");
        out.ok = true; out.mocked = true; return out; }
      NotifySender.sendEmail(cfg, email, subject, html);
      log(scene, mask, hash, activityId, bizKey, "SENT", "");
      out.ok = true; return out;
    } catch (Exception e) {
      String msg = e.getMessage() == null ? "发送失败" : e.getMessage(); if (msg.length() > 450) msg = msg.substring(0, 450);
      out.error = msg; log(scene, mask, hash, activityId, bizKey, "FAILED", msg); return out; } }

  private void log(String scene, String mask, String hash, Long activityId, String bizKey, String status, String err) {
    try { db.update("INSERT INTO notify_send_log(scene, channel, target_mask, target_hash, activity_id, biz_key, status, error_msg) VALUES (?, 'EMAIL', ?, ?, ?, ?, ?, ?)", scene, mask, hash, activityId, bizKey == null ? "" : bizKey, status, err == null ? "" : err); } catch (Exception ignored) {} }
}
