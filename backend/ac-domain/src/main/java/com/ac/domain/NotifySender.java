package com.ac.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import jakarta.mail.internet.InternetAddress;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

/** SMTP 与阿里云短信（Dysms RPC HMAC-SHA1）零重型 SDK 发送器 */
public final class NotifySender {
  private NotifySender() {}

  public static void sendEmail(NotifyConfig c, String to, String subject, String html) {
    if (c.smtpHost == null || c.smtpHost.isBlank()) throw new IllegalArgumentException("请先配置 SMTP 服务器地址");
    if (c.smtpUser == null || c.smtpUser.isBlank()) throw new IllegalArgumentException("请先配置 SMTP 发件邮箱账号");
    try {
      JavaMailSenderImpl sender = new JavaMailSenderImpl();
      sender.setHost(c.smtpHost); sender.setPort(c.smtpPort);
      sender.setUsername(c.smtpUser);
      if (c.smtpPass != null && !c.smtpPass.isEmpty()) sender.setPassword(c.smtpPass);
      Properties p = new Properties();
      p.put("mail.smtp.auth", "true");
      p.put("mail.smtp.connectiontimeout", "8000");
      p.put("mail.smtp.timeout", "10000");
      p.put("mail.smtp.writetimeout", "10000");
      if (c.smtpSsl) p.put("mail.smtp.ssl.enable", "true");
      else p.put("mail.smtp.starttls.enable", "true");
      sender.setJavaMailProperties(p);
      jakarta.mail.internet.MimeMessage mm = sender.createMimeMessage();
      MimeMessageHelper helper = new MimeMessageHelper(mm, true, "UTF-8");
      helper.setFrom(new InternetAddress(c.smtpUser, c.smtpFromName == null || c.smtpFromName.isEmpty() ? "活动通知" : c.smtpFromName, "UTF-8"));
      helper.setTo(to);
      helper.setSubject(subject == null ? "验证码通知" : subject);
      String plain = org.jsoup.Jsoup.parse(html == null ? "" : html).text();
      helper.setText(plain == null ? "" : plain, html == null ? "" : html);
      sender.send(mm);
    } catch (Exception e) {
      String msg = e.getMessage() == null ? "连接或认证失败" : e.getMessage();
      if (msg.length() > 180) msg = msg.substring(0, 180);
      throw new RuntimeException("SMTP 邮件发送失败：" + msg);
    }
  }

  public static void sendSms(NotifyConfig c, String phone, String templateCode, String paramKey, String code) {
    if (c.smsAk.isEmpty() || c.smsSk.isEmpty()) throw new IllegalArgumentException("请先配置阿里云短信 AccessKey ID / Secret");
    if (c.smsSignName == null || c.smsSignName.isBlank()) throw new IllegalArgumentException("请先配置阿里云短信签名名称");
    if (templateCode == null || templateCode.isBlank()) throw new IllegalArgumentException("请先在「消息模板」中填写该场景阿里云审核通过的模板 CODE");
    try {
      Map<String,String> params = new TreeMap<>();
      params.put("AccessKeyId", c.smsAk);
      params.put("Action", "SendSms");
      params.put("Format", "JSON");
      params.put("RegionId", c.smsRegion == null || c.smsRegion.isBlank() ? "cn-hangzhou" : c.smsRegion);
      params.put("SignatureMethod", "HMAC-SHA1");
      params.put("SignatureNonce", UUID.randomUUID().toString());
      params.put("SignatureVersion", "1.0");
      SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
      sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
      params.put("Timestamp", sdf.format(new Date()));
      params.put("Version", "2017-05-25");
      params.put("PhoneNumbers", phone);
      params.put("SignName", c.smsSignName);
      params.put("TemplateCode", templateCode);
      params.put("TemplateParam", new ObjectMapper().writeValueAsString(Map.of(paramKey == null || paramKey.isBlank() ? "code" : paramKey, code)));
      StringBuilder qs = new StringBuilder();
      for (Map.Entry<String,String> en : params.entrySet()) {
        if (qs.length() > 0) qs.append("&");
        qs.append(enc(en.getKey())).append("=").append(enc(en.getValue()));
      }
      String toSign = "POST&" + enc("/") + "&" + enc(qs.toString());
      Mac mac = Mac.getInstance("HmacSHA1");
      mac.init(new SecretKeySpec((c.smsSk + "&").getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
      String signature = Base64.getEncoder().encodeToString(mac.doFinal(toSign.getBytes(StandardCharsets.UTF_8)));
      String body = "Signature=" + enc(signature) + "&" + qs.toString();

      HttpURLConnection conn = (HttpURLConnection) new URL("https://dysmsapi.aliyuncs.com/").openConnection();
      conn.setRequestMethod("POST"); conn.setDoOutput(true);
      conn.setConnectTimeout(8000); conn.setReadTimeout(12000);
      conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=utf-8");
      try (OutputStream os = conn.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
      InputStream is = conn.getResponseCode() >= 400 ? conn.getErrorStream() : conn.getInputStream();
      ByteArrayOutputStream bos = new ByteArrayOutputStream();
      byte[] buf = new byte[4096]; int n;
      if (is != null) { while ((n = is.read(buf)) >= 0) bos.write(buf, 0, n); }
      Map<?,?> resp = new ObjectMapper().readValue(bos.toByteArray(), Map.class);
      Object codeObj = resp.get("Code");
      if (!"OK".equals(String.valueOf(codeObj))) {
        String msg = String.valueOf((resp.get("Message") == null ? "未知错误" : resp.get("Message")));
        throw new RuntimeException("阿里云返回 " + codeObj + "：" + (msg.length() > 140 ? msg.substring(0, 140) : msg));
      }
      conn.disconnect();
    } catch (RuntimeException e) { throw e;
    } catch (Exception e) { throw new RuntimeException("阿里云短信请求异常：" + e.getMessage()); }
  }

  private static String enc(String s) throws Exception {
    return URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
  }
}
