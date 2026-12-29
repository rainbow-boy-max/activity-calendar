package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.domain.NotifyConfig;
import com.ac.domain.NotifySender;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 验证码生成、防刷限频、模板发送与一次性核销 */
@Service
public class VerifyCodeService {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final SecureRandom rnd = new SecureRandom();
  public VerifyCodeService(JdbcTemplate db, CipherProvider cipher) { this.db = db; this.cipher = cipher; }

  public Map<String,Object> switches() {
    NotifyConfig c = NotifyConfig.load(db, cipher);
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("emailEnabled", c.emailChannelEnabled); m.put("smsEnabled", c.smsChannelEnabled);
    m.put("regNeedCode", c.regNeedCode); m.put("loginNeedCode", c.loginNeedCode);
    m.put("resetEnabled", c.resetEnabled); m.put("mockMode", c.mockMode); m.put("codeTtlSeconds", c.codeTtlSeconds);
    m.put("loginPwdEnabled", c.loginPwdEnabled); m.put("loginCodeEnabled", c.loginCodeEnabled);
    return m; }

  public boolean isRegNeedCode() { return NotifyConfig.load(db, cipher).regNeedCode; }
  public boolean isLoginNeedCode() { return NotifyConfig.load(db, cipher).loginNeedCode; }
  public boolean isLoginPwdEnabled() { return NotifyConfig.load(db, cipher).loginPwdEnabled; }
  public boolean isLoginCodeEnabled() { return NotifyConfig.load(db, cipher).loginCodeEnabled; }
  public boolean isResetEnabled() { return NotifyConfig.load(db, cipher).resetEnabled; }

  private String norm(String target) { return target == null ? "" : target.trim().toLowerCase(); }

  public Map<String,Object> sendCode(String scene, String channelIn, String targetIn, String ip) {
    Set<String> scenes = Set.of("REGISTER", "LOGIN", "RESET_PWD");
    if (!scenes.contains(scene)) throw new BizException(ErrorCode.BAD_PARAM.code, "不支持的验证码场景");
    String target = targetIn == null ? "" : targetIn.trim();
    String channel = (channelIn == null || channelIn.isBlank() || "AUTO".equals(channelIn)) ? (target.contains("@") ? "EMAIL" : "SMS") : channelIn;
    if (!Set.of("EMAIL", "SMS").contains(channel)) throw new BizException(ErrorCode.BAD_PARAM.code, "通道仅支持 EMAIL 或 SMS");
    if (channel.equals("EMAIL") && !target.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw new BizException(ErrorCode.BAD_PARAM.code, "请填写有效的邮箱地址");
    if (channel.equals("SMS") && !target.matches("1\\d{10}")) throw new BizException(ErrorCode.BAD_PARAM.code, "请填写 11 位手机号");
    String normTarget = norm(target), bidx = cipher.blindIndex(normTarget);

    NotifyConfig c = NotifyConfig.load(db, cipher);
    if ("RESET_PWD".equals(scene) && !c.resetEnabled) throw new BizException(ErrorCode.FORBIDDEN.code, "密码找回功能未开启");
    if (channel.equals("EMAIL") && !c.emailChannelEnabled) throw new BizException(ErrorCode.FORBIDDEN.code, "邮箱验证码通道未开启");
    if (channel.equals("SMS") && !c.smsChannelEnabled) throw new BizException(ErrorCode.FORBIDDEN.code, "短信验证码通道未开启");
    if ("REGISTER".equals(scene)) {
      Long ex = db.queryForObject("SELECT count(*) FROM c_user WHERE phone_bidx = ? OR email_bidx = ?", Long.class, bidx, bidx);
      if (ex != null && ex > 0) throw new BizException(ErrorCode.DUPLICATE.code, "该手机号/邮箱已注册，请直接登录");
    }

    // ---- 防刷规则（DB 持久化统计，重启不丢）----
    String ipSafe = ip == null ? "" : ip;
    List<Integer> secSince = db.queryForList("SELECT COALESCE(EXTRACT(EPOCH FROM (now() - MAX(created_at)))::int, 9999) FROM verify_code WHERE target_bidx = ? AND scene = ? AND created_at > now() - interval '60 seconds'", Integer.class, bidx, scene);
    int sSince = secSince.isEmpty() || secSince.get(0) == null ? 9999 : secSince.get(0);
    if (sSince < 60) throw new BizException(ErrorCode.RATE_LIMIT.code, "发送过于频繁，请 " + (60 - sSince) + " 秒后重试");
    Long dayCnt = db.queryForObject("SELECT count(*) FROM verify_code WHERE target_bidx = ? AND created_at > now() - interval '24 hours'", Long.class, bidx);
    if (dayCnt != null && dayCnt >= 10) throw new BizException(ErrorCode.RATE_LIMIT.code, "该手机号/邮箱 24 小时内获取验证码次数已达上限（10 次）");
    Long ipMin = db.queryForObject("SELECT count(*) FROM verify_code WHERE ip = ? AND created_at > now() - interval '60 seconds'", Long.class, ipSafe);
    if (ipMin != null && ipMin >= 3) throw new BizException(ErrorCode.RATE_LIMIT.code, "当前网络请求过于频繁，请 1 分钟后再试");
    Long ip10 = db.queryForObject("SELECT count(*) FROM verify_code WHERE ip = ? AND created_at > now() - interval '10 minutes'", Long.class, ipSafe);
    if (ip10 != null && ip10 >= 20) throw new BizException(ErrorCode.RATE_LIMIT.code, "当前网络 10 分钟内发送次数已达上限，请稍后再试");
    Long ipH = db.queryForObject("SELECT count(*) FROM verify_code WHERE ip = ? AND created_at > now() - interval '1 hour'", Long.class, ipSafe);
    if (ipH != null && ipH >= 50) throw new BizException(ErrorCode.RATE_LIMIT.code, "当前网络 1 小时内发送次数已达上限");

    String code = String.format("%06d", rnd.nextInt(1000000));
    String hash = CAccountSupport.sha256Hex(scene + ":" + bidx + ":" + code);
    db.update("UPDATE verify_code SET used = 1 WHERE target_bidx = ? AND scene = ? AND used = 0", bidx, scene); // 新码签发即作废旧码
    db.update("INSERT INTO verify_code(scene, channel, target_bidx, code_hash, exp_at, used, fail_count, ip) VALUES (?,?,?,?,?::timestamptz,0,0,?)",
        scene, channel, bidx, hash, java.time.Instant.now().plusSeconds(c.codeTtlSeconds).toString(), ipSafe);

    if (c.mockMode) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("sent", true); m.put("mock", true); m.put("cooldownSeconds", 60); m.put("ttlSeconds", c.codeTtlSeconds);
      m.put("mockCode", code); m.put("message", "当前为模拟发送模式：未真实外发邮件/短信，请直接使用返回的验证码测试");
      return m; }

    try {
      List<Map<String,Object>> ts = db.queryForList("SELECT subject, content, sms_template_code, sms_param_key FROM msg_template WHERE scene = ? AND channel = ?", scene, channel);
      if (ts.isEmpty()) throw new RuntimeException("未配置该场景的验证码模板");
      Map<String,Object> t = ts.get(0);
      if (channel.equals("EMAIL")) {
        String subj = String.valueOf(t.get("subject")).replace("{{code}}", code), html = String.valueOf(t.get("content")).replace("{{code}}", code);
        NotifySender.sendEmail(c, normTarget, subj, html);
      } else {
        NotifySender.sendSms(c, target, String.valueOf(t.get("sms_template_code")), String.valueOf(t.get("sms_param_key")), code); }
    } catch (Exception e) {
      db.update("DELETE FROM verify_code WHERE code_hash = ?", hash); // 外发失败不占用冷却与记录
      String msg = e.getMessage() == null ? "发送失败" : e.getMessage();
      throw new BizException(ErrorCode.BAD_PARAM.code, msg);
    }
    return Map.of("sent", true, "mock", false, "cooldownSeconds", 60, "ttlSeconds", c.codeTtlSeconds, "message", channel.equals("EMAIL") ? "验证码已发送至邮箱，请查收" : "验证码已发送，请注意查收短信"); }

  public void verifyAndConsume(String scene, String targetRaw, String codeInput) {
    String target = norm(targetRaw), channel = target.contains("@") ? "EMAIL" : "SMS";
    if (target.isEmpty() || codeInput == null || codeInput.trim().isEmpty()) throw new BizException(ErrorCode.CODE_INVALID.code, "请填写验证码");
    String bidx = cipher.blindIndex(target), hash = CAccountSupport.sha256Hex(scene + ":" + bidx + ":" + codeInput.trim());
    List<Map<String,Object>> rows = db.queryForList("SELECT id, code_hash, fail_count, exp_at FROM verify_code WHERE target_bidx = ? AND scene = ? AND used = 0 ORDER BY id DESC LIMIT 1", bidx, scene);
    if (rows.isEmpty()) throw new BizException(ErrorCode.CODE_INVALID.code, "请先获取验证码（或验证码已失效）");
    Map<String,Object> r = rows.get(0);
    long id = ((Number) r.get("id")).longValue();
    Timestamp exp = (Timestamp) r.get("exp_at");
    if (exp.getTime() <= System.currentTimeMillis()) { db.update("UPDATE verify_code SET used = 1 WHERE id = ?", id); throw new BizException(ErrorCode.CODE_INVALID.code, "验证码已过期，请重新获取"); }
    int fails = ((Number) r.get("fail_count")).intValue();
    if (!hash.equals(r.get("code_hash"))) {
      db.update("UPDATE verify_code SET fail_count = fail_count + 1, used = CASE WHEN fail_count + 1 >= 5 THEN 1 ELSE 0 END WHERE id = ?", id);
      int left = Math.max(0, 4 - fails);
      throw new BizException(ErrorCode.CODE_INVALID.code, left > 0 ? "验证码错误，还可尝试 " + left + " 次" : "错误次数过多，验证码已作废，请重新获取"); }
    db.update("UPDATE verify_code SET used = 1 WHERE id = ?", id);
  }
}
