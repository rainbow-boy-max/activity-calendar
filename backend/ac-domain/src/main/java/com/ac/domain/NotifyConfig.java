package com.ac.domain;

import com.ac.crypto.CipherProvider;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

public class NotifyConfig {
  public String smtpHost = "", smtpPass = "", smtpFromName = "", smtpUser = "";
  public int smtpPort = 465;
  public boolean smtpSsl = true, smtpEnabled = false;
  public String smsAk = "", smsSk = "", smsSignName = "", smsRegion = "cn-hangzhou";
  public boolean smsEnabled = false;
  public boolean mockMode = true, emailChannelEnabled = true, smsChannelEnabled = true;
  public boolean regNeedCode = false, loginNeedCode = false, resetEnabled = true;
  public boolean loginPwdEnabled = true, loginCodeEnabled = true;
  public int codeTtlSeconds = 300;

  public static NotifyConfig load(JdbcTemplate db, CipherProvider cipher) {
    NotifyConfig c = new NotifyConfig();
    List<Map<String,Object>> r = db.queryForList("SELECT * FROM notify_channel_cfg WHERE id = 1");
    if (r.isEmpty()) return c;
    Map<String,Object> m = r.get(0);
    c.smtpHost = str(m.get("smtp_host")); c.smtpUser = str(m.get("smtp_user")); c.smtpFromName = str(m.get("smtp_from_name"));
    c.smtpPort = m.get("smtp_port") == null ? 465 : ((Number) m.get("smtp_port")).intValue();
    c.smtpSsl = bool(m.get("smtp_ssl"), true); c.smtpEnabled = bool(m.get("smtp_enabled"), false);
    if (m.get("smtp_pass_enc") != null) try { c.smtpPass = new String(cipher.open((String) m.get("smtp_pass_enc"), "smtp.pass"), StandardCharsets.UTF_8); } catch (Exception ignored) {}
    if (m.get("sms_ak_enc") != null) try { c.smsAk = new String(cipher.open((String) m.get("sms_ak_enc"), "sms.ak"), StandardCharsets.UTF_8); } catch (Exception ignored) {}
    if (m.get("sms_sk_enc") != null) try { c.smsSk = new String(cipher.open((String) m.get("sms_sk_enc"), "sms.sk"), StandardCharsets.UTF_8); } catch (Exception ignored) {}
    c.smsSignName = str(m.get("sms_sign_name"));
    c.smsRegion = m.get("sms_region") == null ? "cn-hangzhou" : String.valueOf(m.get("sms_region"));
    c.smsEnabled = bool(m.get("sms_enabled"), false);
    c.mockMode = bool(m.get("mock_mode"), true);
    c.emailChannelEnabled = bool(m.get("email_channel_enabled"), true);
    c.smsChannelEnabled = bool(m.get("sms_channel_enabled"), true);
    c.regNeedCode = bool(m.get("reg_need_code"), false);
    c.loginPwdEnabled = bool(m.get("login_pwd_enabled"), true);
    c.loginCodeEnabled = bool(m.get("login_code_enabled"), true);
    c.loginNeedCode = bool(m.get("login_need_code"), false);
    c.resetEnabled = bool(m.get("reset_enabled"), true);
    c.codeTtlSeconds = m.get("code_ttl_seconds") == null ? 300 : ((Number) m.get("code_ttl_seconds")).intValue();
    return c;
  }

  public Map<String,Object> safeView() {
    String akMask = smsAk.isEmpty() ? "" : (smsAk.length() >= 8 ? smsAk.substring(0, 4) + "****" + smsAk.substring(smsAk.length() - 4) : "****");
    return Map.ofEntries(
      Map.entry("smtpHost", smtpHost), Map.entry("smtpPort", smtpPort), Map.entry("smtpUser", smtpUser),
      Map.entry("smtpFromName", smtpFromName), Map.entry("smtpSsl", smtpSsl), Map.entry("smtpEnabled", smtpEnabled),
      Map.entry("smtpPassSet", !smtpPass.isEmpty()), Map.entry("smsAkMasked", akMask), Map.entry("smsSkSet", !smsSk.isEmpty()),
      Map.entry("smsSignName", smsSignName), Map.entry("smsRegion", smsRegion), Map.entry("smsEnabled", smsEnabled),
      Map.entry("mockMode", mockMode), Map.entry("emailChannelEnabled", emailChannelEnabled), Map.entry("smsChannelEnabled", smsChannelEnabled),
      Map.entry("regNeedCode", regNeedCode), Map.entry("loginNeedCode", loginNeedCode), Map.entry("resetEnabled", resetEnabled),
      Map.entry("loginPwdEnabled", loginPwdEnabled), Map.entry("loginCodeEnabled", loginCodeEnabled),
      Map.entry("codeTtlSeconds", codeTtlSeconds));
  }
  private static String str(Object o) { return o == null ? "" : String.valueOf(o); }
  private static boolean bool(Object o, boolean def) { return o == null ? def : (Boolean.TRUE.equals(o) || "true".equals(String.valueOf(o)) || ((o instanceof Number) && ((Number) o).intValue() == 1)); }
}
