package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.domain.EmailTemplates;
import com.ac.domain.NotifyConfig;
import com.ac.domain.NotifySender;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** SMTP 邮件与阿里云短信配置、消息模板管理与测试发送（密钥 SM4 加密存储，接口零明文外泄） */
@RestController
@RequestMapping("/api/b/msg")
public class MsgAdminController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final AuditWriter audit;
  public MsgAdminController(JdbcTemplate db, CipherProvider cipher, AuditWriter audit) { this.db = db; this.cipher = cipher; this.audit = audit; }

  private static boolean bval(Object o, boolean def) { return o == null ? def : (o instanceof Boolean b ? b : Boolean.parseBoolean(String.valueOf(o))); }
  private static String sval(Object o, String def) { return o == null ? def : String.valueOf(o); }

  @GetMapping("/config")
  @Requires("activity:read")
  public ApiResponse<Object> config() {
    return ApiResponse.ok(NotifyConfig.load(db, cipher).safeView()); }

  @PutMapping("/config")
  @Requires("config:write")
  public ApiResponse<Object> saveConfig(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    NotifyConfig c = NotifyConfig.load(db, cipher);
    String host = body.containsKey("smtpHost") ? sval(body.get("smtpHost"), "") : c.smtpHost;
    int port = body.get("smtpPort") == null ? c.smtpPort : Integer.parseInt(String.valueOf(body.get("smtpPort")));
    if (port < 1 || port > 65535) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "SMTP 端口需在 1-65535 之间");
    String user = body.containsKey("smtpUser") ? sval(body.get("smtpUser"), "") : c.smtpUser;
    String pass = body.get("smtpPassword") != null && !String.valueOf(body.get("smtpPassword")).isEmpty()
      ? cipher.seal(String.valueOf(body.get("smtpPassword")).getBytes(StandardCharsets.UTF_8), "smtp.pass") : null;
    String fromName = body.containsKey("smtpFromName") ? sval(body.get("smtpFromName"), "") : c.smtpFromName;
    boolean ssl = bval(body.get("smtpSsl"), c.smtpSsl), smtpEn = bval(body.get("smtpEnabled"), c.smtpEnabled);

    String ak = body.get("smsAccessKey") != null && !String.valueOf(body.get("smsAccessKey")).isBlank() ? String.valueOf(body.get("smsAccessKey")).trim() : c.smsAk;
    String sk = body.get("smsSecret") != null && !String.valueOf(body.get("smsSecret")).isEmpty() ? String.valueOf(body.get("smsSecret")) : c.smsSk;
    String akEnc = ak.isEmpty() ? null : cipher.seal(ak.getBytes(StandardCharsets.UTF_8), "sms.ak");
    String skEnc = sk.isEmpty() ? null : cipher.seal(sk.getBytes(StandardCharsets.UTF_8), "sms.sk");
    String sign = body.containsKey("smsSignName") ? sval(body.get("smsSignName"), "") : c.smsSignName;
    String region = body.get("smsRegion") != null && !String.valueOf(body.get("smsRegion")).isBlank() ? String.valueOf(body.get("smsRegion")).trim() : c.smsRegion;
    boolean smsEn = bval(body.get("smsEnabled"), c.smsEnabled), mock = bval(body.get("mockMode"), c.mockMode);
    boolean emCh = bval(body.get("emailChannelEnabled"), c.emailChannelEnabled), smCh = bval(body.get("smsChannelEnabled"), c.smsChannelEnabled);
    boolean regNc = bval(body.get("regNeedCode"), c.regNeedCode), logNc = bval(body.get("loginNeedCode"), c.loginNeedCode), resEn = bval(body.get("resetEnabled"), c.resetEnabled);
    boolean pwdEn = bval(body.get("loginPwdEnabled"), c.loginPwdEnabled), codeEn = bval(body.get("loginCodeEnabled"), c.loginCodeEnabled);
    int ttl = body.get("codeTtlSeconds") == null ? c.codeTtlSeconds : Integer.parseInt(String.valueOf(body.get("codeTtlSeconds")));
    if (ttl < 60 || ttl > 900) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "验证码有效期需在 60-900 秒（1-15 分钟）之间");

    db.update("UPDATE notify_channel_cfg SET smtp_host=?, smtp_port=?, smtp_user=?, smtp_pass_enc=COALESCE(?, smtp_pass_enc), smtp_from_name=?, smtp_ssl=?, smtp_enabled=?, " +
        "sms_ak_enc=?, sms_sk_enc=?, sms_sign_name=?, sms_region=?, sms_enabled=?, mock_mode=?, email_channel_enabled=?, sms_channel_enabled=?, reg_need_code=?, login_need_code=?, reset_enabled=?, login_pwd_enabled=?, login_code_enabled=?, code_ttl_seconds=?, updated_at=now() WHERE id=1",
        host, port, user, pass, fromName, ssl, smtpEn, akEnc, skEnc, sign, region, smsEn, mock, emCh, smCh, regNc, logNc, resEn, pwdEn, codeEn, ttl);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "notify:config:save", "config", "notify_channel_cfg", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(NotifyConfig.load(db, cipher).safeView()); }

  @PostMapping("/config/test-smtp")
  @Requires("config:write")
  public ApiResponse<Object> testSmtp(@RequestBody Map<String,Object> body) {
    String to = body.get("toEmail") == null ? "" : String.valueOf(body.get("toEmail")).trim();
    if (!to.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入有效的测试收件邮箱");
    try {
      NotifyConfig c = NotifyConfig.load(db, cipher);
      NotifySender.sendEmail(c, to, "【活动日历】SMTP 配置测试邮件", "<p>这是一封来自活动管理后台的 SMTP 通道测试邮件，收到即说明邮件通道配置正常。</p>");
      return ApiResponse.ok(Map.of("ok", true, "result", "测试邮件已真实发送，请到收件箱查收"));
    } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); } }

  @PostMapping("/config/test-sms")
  @Requires("config:write")
  public ApiResponse<Object> testSms(@RequestBody Map<String,Object> body) {
    String phone = body.get("phone") == null ? "" : String.valueOf(body.get("phone")).trim();
    if (!phone.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入 11 位测试手机号");
    String tpl = body.get("templateCode") != null ? String.valueOf(body.get("templateCode")).trim() : "";
    if (tpl.isEmpty()) {
      List<String> t = db.queryForList("SELECT sms_template_code FROM msg_template WHERE scene='LOGIN' AND channel='SMS'", String.class);
      if (!t.isEmpty()) tpl = t.get(0); }
    try {
      NotifySender.sendSms(NotifyConfig.load(db, cipher), phone, tpl, "code", "123456");
      return ApiResponse.ok(Map.of("ok", true, "result", "测试短信已真实提交阿里云发送"));
    } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); } }

  @GetMapping("/templates")
  @Requires("activity:read")
  public ApiResponse<Object> templates() {
    return ApiResponse.ok(db.queryForList("SELECT id, scene, channel, subject, content, sms_template_code, sms_param_key FROM msg_template ORDER BY CASE scene WHEN 'REGISTER' THEN 1 WHEN 'LOGIN' THEN 2 ELSE 3 END, channel DESC")); }

  @GetMapping("/templates/meta")
  @Requires("activity:read")
  public ApiResponse<Object> templateMeta() { return ApiResponse.ok(EmailTemplates.sceneMetaList()); }

  @PutMapping("/templates/{id}")
  @Requires("config:write")
  public ApiResponse<Object> updateTemplate(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    List<Map<String,Object>> cur = db.queryForList("SELECT channel, subject, content, sms_template_code, sms_param_key FROM msg_template WHERE id = ?", id);
    if (cur.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "模板不存在");
    Map<String,Object> c = cur.get(0);
    String channel = String.valueOf(c.get("channel"));
    String content = body.containsKey("content") ? sval(body.get("content"), "") : String.valueOf(c.get("content"));
    if (content.isBlank()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "模板内容不能为空");
    if ("EMAIL".equals(channel) && content.length() > 40000) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮件模板内容过长（最多 40000 字）");
    if (!"EMAIL".equals(channel) && content.length() > 5000) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "短信模板内容最多 5000 字");
    String subject = body.containsKey("subject") ? sval(body.get("subject"), "").trim() : String.valueOf(c.get("subject") == null ? "" : c.get("subject"));
    if ("EMAIL".equals(channel) && (subject.isEmpty() || subject.length() > 200)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮件标题需为 1-200 字");
    db.update("UPDATE msg_template SET subject=?, content=?, sms_template_code=?, sms_param_key=?, updated_at=now() WHERE id=?",
        subject, content,
        body.containsKey("smsTemplateCode") ? sval(body.get("smsTemplateCode"), "").trim() : c.get("sms_template_code"),
        body.get("smsParamKey") == null || String.valueOf(body.get("smsParamKey")).isBlank() ? "code" : String.valueOf(body.get("smsParamKey")).trim(), id);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "notify:template:save", "msg_template", String.valueOf(id), 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(Map.of("saved", true)); }

  @PostMapping("/templates/preview")
  @Requires("activity:read")
  public ApiResponse<Object> previewTemplate(@RequestBody Map<String,Object> body) {
    String scene = sval(body.get("scene"), "REGISTER");
    if (EmailTemplates.scene(scene) == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "未知通知场景");
    String subject = sval(body.get("subject"), ""), content = sval(body.get("content"), "");
    if (content.length() > 40000) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮件模板内容过长（最多 40000 字）");
    Map<String,String> vars = EmailTemplates.sampleVars(scene);
    if (body.get("vars") instanceof Map<?,?> vm) for (Map.Entry<?,?> en : vm.entrySet()) { String k = String.valueOf(en.getKey()); if (en.getValue() != null) vars.put(k, String.valueOf(en.getValue())); }
    String html = EmailTemplates.buildEmailCard(scene, content, vars);
    String subj = EmailTemplates.renderSubject(subject, vars, scene);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("subject", subj); out.put("html", html); out.put("text", EmailTemplates.plainText(html));
    return ApiResponse.ok(out); }

  @PostMapping("/templates/test")
  @Requires("config:write")
  public ApiResponse<Object> testTemplate(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String to = sval(body.get("toEmail"), "").trim();
    if (!to.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入有效的测试收件邮箱");
    String scene = sval(body.get("scene"), "REGISTER");
    if (EmailTemplates.scene(scene) == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "未知通知场景");
    String subject = sval(body.get("subject"), ""), content = sval(body.get("content"), "");
    if (content.isBlank()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "模板内容不能为空");
    if (content.length() > 40000) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮件模板内容过长（最多 40000 字）");
    Map<String,String> vars = EmailTemplates.sampleVars(scene);
    String subj = EmailTemplates.renderSubject(subject, vars, scene);
    String html = EmailTemplates.buildFullEmail(scene, subject, content, vars);
    String mask = to.length() > 3 ? to.substring(0, Math.min(2, to.indexOf('@') > 0 ? to.indexOf('@') : 1)) + "***" + to.substring(to.indexOf('@') >= 0 ? to.indexOf('@') : to.length() - 1) : "***";
    try {
      NotifySender.sendEmail(NotifyConfig.load(db, cipher), to, subj, html);
      try { db.update("INSERT INTO notify_send_log(scene, channel, target_mask, biz_key, status, error_msg) VALUES (?, 'EMAIL', ?, 'test', 'SENT', '')", scene, mask); } catch (Exception ignored) {}
      AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
      audit.write(Long.parseLong(p.userId()), p.role(), "notify:template:test", "msg_template", scene, 0, req.getRemoteAddr(), null, null);
      return ApiResponse.ok(Map.of("sent", true, "message", "测试邮件已发送至 " + mask + "，请到收件箱查收（未收到可检查垃圾箱与 SMTP 配置）"));
    } catch (Exception e) {
      String msg = e.getMessage() == null ? "发送失败" : e.getMessage();
      if (msg.length() > 180) msg = msg.substring(0, 180);
      try { db.update("INSERT INTO notify_send_log(scene, channel, target_mask, biz_key, status, error_msg) VALUES (?, 'EMAIL', ?, 'test', 'FAILED', ?)", scene, mask, msg); } catch (Exception ignored) {}
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "测试邮件发送失败：" + msg); } }
}
