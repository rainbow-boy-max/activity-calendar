package com.ac.security;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/** HS256 JWT：sub/role/aud/jti/exp/iat/tv(tokenVersion)。JSON 用 indexOf 提取，避开转义陷阱 */
public class JwtService {
  private final byte[] secret;
  private final long ttlSeconds;
  public JwtService(String secretB64, long ttlSeconds) {
    this.secret = Base64.getDecoder().decode(secretB64);
    this.ttlSeconds = ttlSeconds; }
  public String issue(String subject, String role, String audience, long tokenVersion) { return issue(subject, role, audience, tokenVersion, false, false); }
  /** mcp=必须改密；menr=必须绑定双因子 */
  public String issue(String subject, String role, String audience, long tokenVersion, boolean mcp, boolean menr) { return issue(subject, role, audience, tokenVersion, mcp, menr, ttlSeconds); }
  public String issue(String subject, String role, String audience, long tokenVersion, boolean mcp, boolean menr, long customTtlSeconds) {
    long now = System.currentTimeMillis() / 1000;
    long ttlSeconds = customTtlSeconds;
    String header = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    String payload = "{\"sub\":\"" + subject + "\",\"role\":\"" + role + "\",\"aud\":\"" + audience
        + "\",\"jti\":\"" + UUID.randomUUID() + "\",\"tv\":" + tokenVersion
        + ",\"tv\":" + tokenVersion        + ",\"mcp\":" + (mcp ? 1 : 0) + ",\"menr\":" + (menr ? 1 : 0)        + ",\"iat\":" + now + ",\"exp\":" + (now + ttlSeconds) + "}";
    String h = b64url(header.getBytes(StandardCharsets.UTF_8));
    String p = b64url(payload.getBytes(StandardCharsets.UTF_8));
    return h + "." + p + "." + b64url(hmac(h, p)); }
  public Claims parse(String token, String expectedAudience) {
    String[] p = token.split("\\.");
    if (p.length != 3) throw new JwtException("bad token");
    if (!Argon2idHasher.constantEquals(hmac(p[0], p[1]), Base64.getUrlDecoder().decode(p[2])))
      throw new JwtException("bad signature");
    String json = new String(Base64.getUrlDecoder().decode(p[1]), StandardCharsets.UTF_8);
    Claims c = new Claims();
    c.sub = str(json, "sub"); c.role = str(json, "role"); c.aud = str(json, "aud");
    c.jti = str(json, "jti");
    c.exp = Long.parseLong(num(json, "exp")); c.tv = Long.parseLong(num(json, "tv"));
    c.mcp = "1".equals(num(json, "mcp")); c.menr = "1".equals(num(json, "menr"));
    if (!c.aud.equals(expectedAudience)) throw new JwtException("wrong audience");
    if (System.currentTimeMillis() / 1000 >= c.exp) throw new JwtException("expired");
    return c; }
  private static String str(String json, String key) {
    String needle = "\"" + key + "\":";
    int k = json.indexOf(needle);
    if (k < 0) return null;
    int next = k + needle.length();
    if (next < json.length() && json.charAt(next) == '"') {
      int end = json.indexOf('"', next + 1);
      return end < 0 ? null : json.substring(next + 1, end); }
    int end = json.indexOf(',', next);
    int end2 = json.indexOf('}', next);
    if (end < 0 || (end2 >= 0 && end2 < end)) end = end2;
    return end < 0 ? null : json.substring(next, end).trim(); }
  private static String num(String json, String key) {
    String v = str(json, key);
    return v == null ? "0" : v; }
  private byte[] hmac(String a, String b) {
    try { Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(secret, "HmacSHA256"));
      return mac.doFinal((a + "." + b).getBytes(StandardCharsets.UTF_8)); }
    catch (Exception e) { throw new IllegalStateException(e); } }
  private static String b64url(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
  public static class Claims { public String sub, role, aud, jti; public long exp, tv; public boolean mcp, menr; }
}
