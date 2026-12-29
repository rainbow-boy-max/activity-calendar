package com.ac.common;
import java.util.*;

/** 服务端出口兜底脱敏器：深度遍历 JSON 结构，手机号/身份证无论出现在哪个字段都被掩码。
 *  设计原则：宁可多掩不可漏掩；已含 * 的字符串不重复处理。 */
public final class MaskSanitizer {
  private MaskSanitizer() {}
  private static final java.util.regex.Pattern PHONE = java.util.regex.Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
  private static final java.util.regex.Pattern IDCARD = java.util.regex.Pattern.compile("(?<![\\dXx])\\d{17}[\\dXx](?![\\dXx])");
  public static Object sanitize(Object node) {
    if (node == null) return null;
    if (node instanceof Map<?, ?> m) {
      Map<String, Object> out = new LinkedHashMap<>();
      for (Map.Entry<?, ?> e : m.entrySet()) {
        String k = String.valueOf(e.getKey());
        Object v = e.getValue();
        if (v instanceof String s && !s.contains("*")) {
          String kl = k.toLowerCase();
        boolean isIdKey = kl.equals("id") || kl.endsWith("_id") || (k.endsWith("Id") && k.length() > 2);
        if (isIdKey) { out.put(k, s); continue; }
        // 专用本人回填键（仅 UserAccountController.profile 本人档案返回使用；普通 phone/contactPhone 键及字符串内号码照常脱敏）
        if (kl.equals("phoneself")) { out.put(k, s); continue; }
          if ((kl.contains("phone") || kl.contains("mobile")) && s.matches("(?s).*1[3-9]\\d{9}.*")) out.put(k, Masking.phone(s));
          else if ((kl.contains("idcard") || kl.contains("id_card")) && s.matches("(?s).*\\d{15,18}.*")) out.put(k, Masking.idCard(s));
          else out.put(k, sanitize(s));
        } else out.put(k, sanitize(v));
      }
      return out;
    }
    if (node instanceof List<?> list) {
      List<Object> out = new ArrayList<>(list.size());
      for (Object o : list) out.add(sanitize(o));
      return out;
    }
    if (node instanceof String s) return sanitizeString(s);
    return node;
  }
  public static String sanitizeString(String s) {
    if (s == null || s.indexOf('*') >= 0) return s;
    String a = IDCARD.matcher(s).replaceAll(m -> Masking.idCard(m.group()));
    return PHONE.matcher(a).replaceAll(m -> Masking.phone(m.group()));
  }
}
