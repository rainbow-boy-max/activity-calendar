package com.ac.domain;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 精美邮件模板引擎：scene 元数据 + 默认正文模板 + 统一响应式邮件外壳（内联样式，兼容 Gmail/QQ/163/Outlook/手机端）。
 * msg_template.content 保存「正文内容区 HTML 片段」（支持 {{变量}} 占位符，可用后台可视化编辑器修改），
 * 发送/预览时由本类自动套上统一品牌外壳（顶部渐变强调条、站点 Logo 字标、白色卡片、页脚），并对最终 HTML 做白名单清洗。
 */
public final class EmailTemplates {
  private EmailTemplates() {}

  public static class SceneDef {
    public String code, label, group, accent, defaultSubject, defaultBody;
    public boolean sms;
    public List<String> placeholders = new ArrayList<>();
    public Map<String,String> sample = new LinkedHashMap<>();
  }

  private static final String FONT = "-apple-system,BlinkMacSystemFont,'PingFang SC','Hiragino Sans GB','Microsoft YaHei','Segoe UI',Helvetica,Arial,sans-serif";
  private static final List<SceneDef> SCENES = new ArrayList<>();
  private static final Set<String> RAW_KEYS = Set.of("reward_body", "reward_block");
  private static final Pattern PH = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_]+)\\s*\\}\\}");

  private static final String H2 = "margin:0 0 14px;font-size:22px;line-height:1.45;font-weight:700;color:#111827;";
  private static final String P = "margin:0 0 12px;font-size:15px;line-height:1.85;color:#374151;";
  private static final String SMALL = "margin:14px 0 0;font-size:13px;line-height:1.8;color:#6B7280;";
  private static final String BOX = "background:#F8FAFC;border:1px solid #E8ECF4;border-radius:12px;padding:16px 18px;margin:16px 0;font-size:14px;line-height:1.95;color:#374151;";
  private static final String BTN_WRAP = "text-align:center;margin:24px 0 8px;";
  private static final String BTN = "display:inline-block;background:#2F5BEA;color:#ffffff;text-decoration:none;font-size:15px;font-weight:600;line-height:1.2;padding:13px 30px;border-radius:10px;";
  private static final String BADGE = "display:inline-block;font-size:12px;font-weight:700;letter-spacing:1px;border-radius:999px;padding:4px 12px;margin-bottom:12px;";

  private static String otpBody(String title, String desc) {
    return "<h2 style=\"" + H2 + "\">" + title + "</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">" + desc + "</p>"
        + "<div style=\"background:#F0F5FF;border:1px solid #D6E4FF;border-radius:14px;padding:22px 16px;text-align:center;margin:18px 0;\">"
        + "<div style=\"font-size:12px;color:#6B7280;letter-spacing:2px;margin-bottom:8px;\">本次验证码</div>"
        + "<div style=\"font-size:34px;font-weight:800;letter-spacing:10px;color:#2F5BEA;font-family:Menlo,Consolas,'Courier New',monospace;\">{{code}}</div>"
        + "<div style=\"font-size:12px;color:#6B7280;margin-top:10px;\">{{ttl_minutes}} 分钟内有效，仅可使用一次</div></div>"
        + "<p style=\"" + SMALL + "\">如非本人操作，请忽略本邮件并注意账号安全；请勿将此验证码告知任何人。</p>";
  }

  private static SceneDef add(String code, String label, String group, boolean sms, String accent, String subject, String body, String... ph) {
    SceneDef s = new SceneDef();
    s.code = code; s.label = label; s.group = group; s.sms = sms; s.accent = accent; s.defaultSubject = subject; s.defaultBody = body;
    s.placeholders.addAll(Arrays.asList(ph));
    SCENES.add(s);
    return s;
  }

  static {
    add("REGISTER", "注册验证码", "CODE", true, "#2F5BEA", "【{{site_name}}】注册验证码",
        otpBody("注册验证码", "您正在注册 {{site_name}} 账号，请在注册页面输入以下验证码完成验证。"), "site_name", "user_name", "code", "ttl_minutes");
    add("LOGIN", "登录验证码", "CODE", true, "#2F5BEA", "【{{site_name}}】登录验证码",
        otpBody("登录验证码", "您正在登录 {{site_name}}，请在登录页面输入以下验证码完成验证。"), "site_name", "user_name", "code", "ttl_minutes");
    add("RESET_PWD", "找回密码验证码", "CODE", true, "#2F5BEA", "【{{site_name}}】找回密码验证码",
        otpBody("找回密码验证码", "您正在重置 {{site_name}} 账号的登录密码，请在找回密码页面输入以下验证码。"), "site_name", "user_name", "code", "ttl_minutes");

    add("REG_REVIEW", "活动报名审核通知", "BIZ", false, "#16A34A", "【{{site_name}}】报名审核结果通知：{{activity_title}}",
        "<h2 style=\"" + H2 + "\">报名审核结果通知</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">您报名的活动「<strong>{{activity_title}}</strong>」已完成审核，结果如下：</p>"
        + "<div style=\"background:#F0FDF4;border:1px solid #BBF7D0;border-radius:12px;padding:16px 18px;margin:18px 0;\">"
        + "<div style=\"font-size:18px;font-weight:700;color:#166534;margin-bottom:6px;\">{{result}}</div>"
        + "<div style=\"font-size:13.5px;color:#4B5563;line-height:1.8;\">审核说明：{{reason}}</div></div>"
        + "<p style=\"margin:0 0 12px;font-size:13.5px;color:#6B7280;\">审核时间：{{time}}</p>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">查看活动详情</a></div>"
        + "<p style=\"" + SMALL + "\">如对审核结果有疑问，可直接联系活动主办方。</p>",
        "site_name", "user_name", "activity_title", "result", "reason", "time", "activity_url");

    add("VOUCHER_REVIEW", "活动凭证审核通知", "BIZ", false, "#16A34A", "【{{site_name}}】活动凭证审核结果通知：{{activity_title}}",
        "<h2 style=\"" + H2 + "\">活动凭证审核结果通知</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">您为活动「<strong>{{activity_title}}</strong>」提交的活动凭证已完成审核，结果如下：</p>"
        + "<div style=\"background:#F0FDF4;border:1px solid #BBF7D0;border-radius:12px;padding:16px 18px;margin:18px 0;\">"
        + "<div style=\"font-size:18px;font-weight:700;color:#166534;margin-bottom:6px;\">{{result}}</div>"
        + "<div style=\"font-size:13.5px;color:#4B5563;line-height:1.8;\">审核说明：{{reason}}</div></div>"
        + "<p style=\"margin:0 0 12px;font-size:13.5px;color:#6B7280;\">审核时间：{{time}}</p>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">查看活动与凭证</a></div>"
        + "<p style=\"" + SMALL + "\">若凭证被驳回，请按审核说明修改后重新提交。</p>",
        "site_name", "user_name", "activity_title", "result", "reason", "time", "activity_url");

    add("NEW_ACTIVITY", "新活动通知", "BIZ", false, "#2F5BEA", "【{{site_name}}】新活动上线：{{activity_title}}",
        "<span style=\"" + BADGE + "background:#EFF6FF;color:#1D4ED8;\">新活动上线</span>"
        + "<h2 style=\"" + H2 + "\">{{activity_title}}</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">新的活动已经上线，欢迎查看详情并报名参加。</p>"
        + "<div style=\"" + BOX + "\"><div><strong>活动时间：</strong>{{start_time}} 至 {{end_time}}</div>"
        + "<div><strong>报名截止：</strong>{{reg_end_time}}</div>"
        + "<div><strong>活动地点：</strong>{{location}}</div>"
        + "<div><strong>活动分类：</strong>{{category}}</div></div>"
        + "<p style=\"" + P + "\">{{summary}}</p>{{reward_block}}"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">查看活动详情</a></div>",
        "site_name", "user_name", "activity_title", "summary", "category", "start_time", "end_time", "reg_end_time", "location", "reward_name", "reward_block", "activity_url");

    add("ACTIVITY_START", "活动开始通知", "BIZ", false, "#059669", "【{{site_name}}】活动即将开始：{{activity_title}}",
        "<span style=\"" + BADGE + "background:#ECFDF5;color:#047857;\">活动开始提醒</span>"
        + "<h2 style=\"" + H2 + "\">{{activity_title}}</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">您报名的活动即将开始，请留意时间安排，按时参加。</p>"
        + "<div style=\"" + BOX + "\"><div><strong>开始时间：</strong>{{start_time}}</div>"
        + "<div><strong>活动地点：</strong>{{location}}</div></div>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">查看活动详情</a></div>"
        + "<p style=\"" + SMALL + "\">祝您活动愉快！</p>",
        "site_name", "user_name", "activity_title", "start_time", "location", "activity_url");

    add("QUOTA_ADDED", "名额补充通知", "BIZ", false, "#D97706", "【{{site_name}}】名额已补充：{{activity_title}}",
        "<span style=\"" + BADGE + "background:#FFFBEB;color:#B45309;\">名额已补充</span>"
        + "<h2 style=\"" + H2 + "\">{{activity_title}}</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">活动「<strong>{{activity_title}}</strong>」已补充报名名额，现在可以继续报名。</p>"
        + "<div style=\"" + BOX + "\"><div><strong>当前剩余名额：</strong>{{quota_left}} / {{quota_total}} 席</div>"
        + "<div><strong>报名截止：</strong>{{reg_end_time}}</div></div>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">立即报名</a></div>"
        + "<p style=\"" + SMALL + "\">名额有限，报满即止。</p>",
        "site_name", "user_name", "activity_title", "quota_left", "quota_total", "reg_end_time", "activity_url");

    add("ACTIVITY_END", "活动结束通知", "BIZ", false, "#4B5563", "【{{site_name}}】活动已结束：{{activity_title}}",
        "<span style=\"" + BADGE + "background:#F3F4F6;color:#4B5563;\">活动已结束</span>"
        + "<h2 style=\"" + H2 + "\">{{activity_title}}</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">活动「<strong>{{activity_title}}</strong>」已于 {{end_time}} 结束，感谢您的关注与参与。</p>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{activity_url}}\" target=\"_blank\" rel=\"noopener\" style=\"display:inline-block;background:#F3F4F6;color:#374151;text-decoration:none;font-size:15px;font-weight:600;padding:13px 30px;border-radius:10px;\">查看活动详情</a></div>"
        + "<p style=\"" + SMALL + "\">后续更多精彩活动，欢迎持续关注 {{site_name}}。</p>",
        "site_name", "user_name", "activity_title", "end_time", "activity_url");

    add("REWARD", "奖励发放通知", "BIZ", false, "#7C3AED", "【{{site_name}}】奖励发放通知：{{reward_name}}",
        "<span style=\"" + BADGE + "background:#F5F3FF;color:#6D28D9;\">奖励发放</span>"
        + "<h2 style=\"" + H2 + "\">您有一份活动奖励待查收</h2>"
        + "<p style=\"" + P + "\">您好，{{user_name}}：</p>"
        + "<p style=\"" + P + "\">恭喜您在活动「<strong>{{activity_title}}</strong>」中获得奖励：</p>"
        + "<div style=\"background:#F5F3FF;border:1px solid #DDD6FE;border-radius:12px;padding:16px 18px;margin:16px 0;\">"
        + "<div style=\"font-size:18px;font-weight:700;color:#5B21B6;\">{{reward_name}}</div>"
        + "<div style=\"font-size:13px;color:#6B7280;margin-top:4px;\">{{reward_type}}</div></div>"
        + "<div style=\"background:#FAFAFB;border:1px dashed #D1D5DB;border-radius:12px;padding:16px 18px;margin:16px 0;font-size:14.5px;line-height:1.85;color:#374151;\">{{reward_body}}</div>"
        + "<div style=\"" + BTN_WRAP + "\"><a href=\"{{reward_url}}\" target=\"_blank\" rel=\"noopener\" style=\"" + BTN + "\">查看我的奖励</a></div>"
        + "<p style=\"" + SMALL + "\">请妥善保管奖励内容，虚拟奖励请勿转发他人；实物奖励发货后可在「我的奖励」查看快递单号。</p>",
        "site_name", "user_name", "activity_title", "reward_name", "reward_type", "reward_body", "tracking_no", "reward_url");
  }

  private static final Map<String,String> BASE_SAMPLE = new LinkedHashMap<>();
  static {
    BASE_SAMPLE.put("site_name", "活动中心"); BASE_SAMPLE.put("tagline", "发现值得参与的活动"); BASE_SAMPLE.put("site_url", "https://activity.example.com");
    BASE_SAMPLE.put("user_name", "示例用户"); BASE_SAMPLE.put("code", "826413"); BASE_SAMPLE.put("ttl_minutes", "5"); BASE_SAMPLE.put("time", "2027-01-01 12:00");
    BASE_SAMPLE.put("activity_title", "春日咖啡品鉴与手冲沙龙"); BASE_SAMPLE.put("activity_url", "https://activity.example.com/#activity=ACDEMO01");
    BASE_SAMPLE.put("result", "审核通过"); BASE_SAMPLE.put("reason", "资料齐全，欢迎参加！"); BASE_SAMPLE.put("summary", "一起品鉴当季精品咖啡豆，学习手冲技巧，结识同好。");
    BASE_SAMPLE.put("category", "咖啡品鉴"); BASE_SAMPLE.put("start_time", "2027-01-15 14:00"); BASE_SAMPLE.put("end_time", "2027-01-15 17:00");
    BASE_SAMPLE.put("reg_end_time", "2027-01-14 18:00"); BASE_SAMPLE.put("location", "上海市徐汇区 · 梧桐咖啡馆");
    BASE_SAMPLE.put("reward_name", "春日限定咖啡礼盒"); BASE_SAMPLE.put("reward_type", "实物奖励"); BASE_SAMPLE.put("tracking_no", "SF1234567890");
    BASE_SAMPLE.put("reward_url", "https://activity.example.com/#/rewards"); BASE_SAMPLE.put("quota_left", "12"); BASE_SAMPLE.put("quota_total", "30");
    BASE_SAMPLE.put("reward_body", "<p style=\"margin:0 0 8px;\">您的专属兑换码：<strong>ACCAFE-2027-8888</strong></p><p style=\"margin:0;color:#6B7280;\">请于 2027-02-28 前在活动页面兑换使用。</p>");
  }

  public static List<SceneDef> scenes() { return Collections.unmodifiableList(SCENES); }
  public static SceneDef scene(String code) { for (SceneDef s : SCENES) if (s.code.equals(code)) return s; return null; }
  public static String defaultSubject(String code) { SceneDef s = scene(code); return s == null ? "" : s.defaultSubject; }
  public static String defaultBody(String code) { SceneDef s = scene(code); return s == null ? "" : s.defaultBody; }

  public static List<Map<String,Object>> sceneMetaList() {
    List<Map<String,Object>> out = new ArrayList<>();
    for (SceneDef s : SCENES) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("code", s.code); m.put("label", s.label); m.put("group", s.group); m.put("sms", s.sms); m.put("accent", s.accent);
      m.put("placeholders", s.placeholders); m.put("defaultSubject", s.defaultSubject); m.put("defaultBody", s.defaultBody);
      Map<String,String> sv = sampleVars(s.code);
      m.put("sampleVars", sv);
      m.put("sampleSubject", renderSubject(s.defaultSubject, sv, s.code));
      m.put("samplePreviewHtml", buildEmailCard(s.code, s.defaultBody, sv));
      out.add(m);
    }
    return out; }

  public static Map<String,String> sampleVars(String code) {
    Map<String,String> m = new LinkedHashMap<>(BASE_SAMPLE);
    if ("REG_REVIEW".equals(code) || "VOUCHER_REVIEW".equals(code)) m.put("result", "审核通过");
    return m; }

  public static Map<String,String> prepareVars(String code, Map<String,String> in) {
    Map<String,String> m = new LinkedHashMap<>();
    m.put("site_name", "活动中心"); m.put("tagline", "发现值得参与的活动");
    if (in != null) for (Map.Entry<String,String> e : in.entrySet()) if (e.getKey() != null && e.getValue() != null) m.put(e.getKey(), e.getValue());
    if (isBlank(m.get("site_url"))) m.put("site_url", "https://activity.example.com");
    if (isBlank(m.get("user_name"))) m.put("user_name", "用户");
    if (isBlank(m.get("ttl_minutes"))) m.put("ttl_minutes", "5");
    if (isBlank(m.get("time"))) m.put("time", "");
    if (isBlank(m.get("reason"))) m.put("reason", "无");
    if (isBlank(m.get("activity_url"))) m.put("activity_url", m.get("site_url"));
    if (isBlank(m.get("reward_url"))) m.put("reward_url", m.get("site_url"));
    if (isBlank(m.get("result"))) m.put("result", "审核通过");
    String rn = m.get("reward_name");
    if (rn != null && !rn.isBlank()) {
      m.put("reward_block", "<div style=\"background:#F5F3FF;border:1px solid #DDD6FE;border-radius:12px;padding:12px 16px;margin:14px 0;font-size:14px;color:#5B21B6;\"><strong>活动奖励：</strong>" + esc(rn) + "</div>");
    } else m.put("reward_block", "");
    if (isBlank(m.get("reward_body"))) m.put("reward_body", "");
    return m; }

  public static String renderSubject(String subject, Map<String,String> vars, String sceneCode) {
    String s = (subject == null || subject.isBlank()) ? defaultSubject(sceneCode) : subject;
    Map<String,String> m = prepareVars(sceneCode, vars);
    StringBuffer sb = new StringBuffer();
    Matcher mt = PH.matcher(s);
    while (mt.find()) { String v = m.get(mt.group(1)); mt.appendReplacement(sb, Matcher.quoteReplacement(v == null ? "" : v.replace("\r", " ").replace("\n", " "))); }
    mt.appendTail(sb);
    String out = sb.toString().trim();
    return out.length() > 180 ? out.substring(0, 180) : out; }

  public static String buildEmailCard(String sceneCode, String fragment, Map<String,String> vars) {
    SceneDef def = scene(sceneCode);
    String accent = def == null ? "#2F5BEA" : def.accent;
    Map<String,String> m = prepareVars(sceneCode, vars);
    String body = replacePlaceholders(fragment != null && !fragment.isBlank() ? fragment : defaultBody(sceneCode), m);
    String site = esc(m.getOrDefault("site_name", "活动中心"));
    String tagline = esc(m.getOrDefault("tagline", ""));
    String first = site.isEmpty() ? "活" : site.substring(0, 1);
    String footerExtra = esc(m.getOrDefault("footer_text", ""));
    String card = "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"background:#F3F5FA;margin:0;padding:0;font-family:" + FONT + ";\">"
        + "<tr><td align=\"center\" style=\"padding:24px 12px;\">"
        + "<table role=\"presentation\" width=\"600\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"width:600px;max-width:100%;border-collapse:separate;\">"
        + "<tr><td style=\"padding:0 4px 14px 4px;\"><table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr>"
        + "<td width=\"42\" valign=\"middle\"><div style=\"width:40px;height:40px;border-radius:11px;background:#2F5BEA;color:#ffffff;font-size:20px;font-weight:700;line-height:40px;text-align:center;\">" + first + "</div></td>"
        + "<td valign=\"middle\" style=\"padding-left:10px;font-size:17px;font-weight:700;color:#111827;\">" + site + "</td>"
        + "<td valign=\"middle\" align=\"right\" style=\"font-size:12px;color:#8A90A0;\">" + tagline + "</td>"
        + "</tr></table></td></tr>"
        + "<tr><td style=\"background:#ffffff;border:1px solid #E8ECF4;border-radius:16px;overflow:hidden;\">"
        + "<div style=\"height:5px;background:" + accent + ";font-size:0;line-height:0;\">&nbsp;</div>"
        + "<div style=\"padding:28px 26px 22px 26px;color:#1F2937;font-size:15px;line-height:1.85;word-break:break-word;\">" + body + "</div>"
        + "</td></tr>"
        + "<tr><td align=\"center\" style=\"padding:16px 8px 0 8px;font-size:12px;line-height:1.8;color:#8A90A0;\">"
        + (footerExtra.isEmpty() ? (site + (tagline.isEmpty() ? "" : " · " + tagline)) : footerExtra)
        + "<br>本邮件由 " + site + " 系统自动发送，请勿直接回复。</td></tr>"
        + "</table></td></tr></table>";
    return cleanEmailHtml(card); }

  public static String buildFullEmail(String sceneCode, String subject, String fragment, Map<String,String> vars) {
    Map<String,String> m = prepareVars(sceneCode, vars);
    String subj = esc(renderSubject(subject, m, sceneCode));
    String card = buildEmailCard(sceneCode, fragment, m);
    return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta name=\"color-scheme\" content=\"light only\"><title>" + subj + "</title></head>"
        + "<body style=\"margin:0;padding:0;background:#F3F5FA;\">" + card + "</body></html>"; }

  public static String plainText(String html) {
    try { Document d = Jsoup.parse(html == null ? "" : html); d.select("style,script,head").remove(); return d.text(); } catch (Exception e) { return HtmlSanitizer.clean(html); } }

  private static String replacePlaceholders(String tpl, Map<String,String> vars) {
    if (tpl == null) return "";
    Matcher mt = PH.matcher(tpl);
    StringBuffer sb = new StringBuffer();
    while (mt.find()) {
      String k = mt.group(1), v = vars.get(k);
      String rep = v == null ? "" : (RAW_KEYS.contains(k) ? v : esc(v));
      mt.appendReplacement(sb, Matcher.quoteReplacement(rep)); }
    mt.appendTail(sb);
    return sb.toString(); }

  private static String esc(String s) {
    if (s == null) return "";
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;"); }
  private static boolean isBlank(String s) { return s == null || s.isBlank(); }

  private static Safelist emailSafelist() {
    Safelist s = new Safelist();
    String[] tags = {"table","thead","tbody","tfoot","tr","td","th","div","span","p","br","hr","a","img","strong","b","em","i","u","small","h1","h2","h3","h4","h5","h6","ul","ol","li","blockquote","pre","code","center","font","s","strike","del","sub","sup","u"};
    s.addTags(tags);
    String[] common = {"style","class","align","valign","width","height","bgcolor","role","border","cellpadding","cellspacing","colspan","rowspan","dir","lang","title"};
    for (String t : tags) s.addAttributes(t, common);
    s.addAttributes("a", "href", "target", "rel", "class", "data-ext-doc", "data-ext-title", "data-ext-platform"); s.addAttributes("img", "src", "alt", "title");
    s.addProtocols("a", "href", "http", "https", "mailto"); s.addProtocols("img", "src", "http", "https");
    s.preserveRelativeLinks(false);
    return s; }

  public static String cleanEmailHtml(String html) {
    if (html == null) return "";
    try { return Jsoup.clean(html, "https://mail.example.invalid/", emailSafelist(), new Document.OutputSettings().prettyPrint(false)); }
    catch (Exception e) { return esc(html); } }

  /** 启动时补齐 10 个场景的邮件模板并升级旧版 3 个验证码默认模板为精美默认（不覆盖管理员自定义内容）；短信模板保持原样。 */
  public static synchronized void ensureTemplates(JdbcTemplate db) {
    for (SceneDef s : SCENES) {
      List<Map<String,Object>> rows = db.queryForList("SELECT id, subject, content FROM msg_template WHERE scene = ? AND channel = 'EMAIL'", s.code);
      if (rows.isEmpty()) {
        try { db.update("INSERT INTO msg_template(scene, channel, subject, content, sms_template_code, sms_param_key) VALUES (?, 'EMAIL', ?, ?, '', 'code')", s.code, s.defaultSubject, s.defaultBody); } catch (Exception ignored) {}
        continue; }
      Map<String,Object> r = rows.get(0);
      String oldSubject = r.get("subject") == null ? "" : String.valueOf(r.get("subject"));
      String oldContent = r.get("content") == null ? "" : String.valueOf(r.get("content"));
      boolean legacyOtp = s.sms && oldContent.length() < 500 && oldContent.contains("{{code}}") && (oldContent.contains("<p>您好") || oldContent.contains("您的注册验证码") || oldContent.contains("您的登录验证码") || oldContent.contains("密码重置验证码") || oldSubject.contains("Freeshare活动中心"));
      if (legacyOtp) {
        try { db.update("UPDATE msg_template SET subject = ?, content = ?, updated_at = now() WHERE id = ?", s.defaultSubject, s.defaultBody, r.get("id")); } catch (Exception ignored) {} } }
  }
}
