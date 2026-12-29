package com.ac.client;
import com.ac.crypto.CipherProvider;
import com.ac.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

public class CAccountSupport {
  public static Long resolveUserId(JwtService jwt, JdbcTemplate db, String auth) {
    if (auth == null || !auth.startsWith("Bearer ")) return null;
    try {
      JwtService.Claims c = jwt.parse(auth.substring(7), "c");
      if (!"C_USER".equals(c.role) || c.sub == null) return null;
      long uid = Long.parseLong(c.sub);
      List<Integer> st = db.queryForList("SELECT status FROM c_user WHERE id = ?", Integer.class, uid);
      return (!st.isEmpty() && st.get(0) == 1) ? uid : null;
    } catch (Exception e) { return null; }
  }

  public static Map<String,Object> verifyRegAccess(JdbcTemplate db, CipherProvider cipher, String code, String retrieveCode, String tail4) {
    if (retrieveCode == null || retrieveCode.isBlank() || tail4 == null || tail4.isBlank())
      throw new BizException(5003, "请填写报名取回码与手机号后 4 位");
    List<Map<String,Object>> acts = db.queryForList("SELECT id FROM act_activity WHERE code = ? AND deleted = 0", code);
    if (acts.isEmpty()) throw new BizException(4001, "活动不存在");
    long aid = ((Number) acts.get(0).get("id")).longValue();
    List<Map<String,Object>> rs = db.queryForList("SELECT id, status, contact_phone_enc FROM reg_registration WHERE activity_id = ? AND retrieve_code_hash = ? AND deleted = 0", aid, sha256Hex(retrieveCode.trim()));
    if (rs.isEmpty()) throw new BizException(5003, "取回凭据无效（未找到该活动的报名记录）");
    Map<String,Object> r = rs.get(0);
    String phone = new String(cipher.open((String) r.get("contact_phone_enc"), "reg.phone"), StandardCharsets.UTF_8);
    if (!phone.endsWith(tail4.trim())) throw new BizException(5003, "取回凭据无效（手机号后 4 位不匹配）");
    if ("CANCELLED".equals(r.get("status")) || "REJECTED".equals(r.get("status")))
      throw new BizException(3001, "该报名已取消或未通过审核，暂不可使用该权益");
    return r; }

  public static String maskEmail(String e) { int at = e.indexOf('@'); return at <= 1 ? "***" + (at > 0 ? e.substring(at) : "") : e.charAt(0) + "***" + e.substring(at); }

  public static String sha256Hex(String s) {
    try {
      byte[] b = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(); for (byte x : b) sb.append(String.format("%02x", x));
      return sb.toString();
    } catch (Exception e) { throw new IllegalStateException(e); }
  }

  @SuppressWarnings("unchecked")
  public static Map<String,String> stringMap(Object o) {
    Map<String,String> out = new LinkedHashMap<>();
    if (o instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) {
      if (e.getKey() != null && e.getValue() != null) out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue())); }
    return out; }
}
