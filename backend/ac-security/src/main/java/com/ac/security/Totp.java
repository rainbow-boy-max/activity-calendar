package com.ac.security;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;

/** RFC 6238 TOTP：HMAC-SHA1、30s 步长、6 位、±1 窗口。Base32 为内置实现（java.util 无 Base32） */
public class Totp {
  private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  private final int window;
  public Totp() { this(1); }
  public Totp(int window) { this.window = window; }
  public String generate(Base32Key secret, long epochSecond) {
    long counter = epochSecond / 30;
    byte[] h = hmacSha1(secret.bytes(), ByteBuffer.allocate(8).putLong(counter).array());
    int off = h[h.length - 1] & 0x0F;
    int bin = ((h[off] & 0x7F) << 24) | ((h[off+1] & 0xFF) << 16) | ((h[off+2] & 0xFF) << 8) | (h[off+3] & 0xFF);
    return String.format("%06d", bin % 1_000_000); }
  public boolean verify(Base32Key secret, String code, long epochSecond) {
    if (code == null || code.length() != 6 || !code.chars().allMatch(c -> c >= '0' && c <= '9')) return false;
    long now = epochSecond / 30;
    for (long d = -window; d <= window; d++) {
      if (generate(secret, (now + d) * 30).equals(code)) return true; }
    return false; }
  static byte[] hmacSha1(byte[] key, byte[] msg) {
    try { Mac mac = Mac.getInstance("HmacSHA1"); mac.init(new SecretKeySpec(key, "HmacSHA1")); return mac.doFinal(msg); }
    catch (Exception e) { throw new IllegalStateException(e); } }
  /** RFC 4648 Base32（无填充），自实现 */
  public static class Base32Key {
    private final byte[] raw;
    public Base32Key(byte[] raw) { this.raw = raw.clone(); }
    public static Base32Key fromBase32(String s) { return new Base32Key(decode32(s.toUpperCase().replace("=", ""))); }
    public String toBase32() { return encode32(raw); }
    public byte[] bytes() { return raw.clone(); }
    private static String encode32(byte[] data) {
      StringBuilder out = new StringBuilder();
      int buf = 0, bits = 0;
      for (byte b : data) { buf = (buf << 8) | (b & 0xFF); bits += 8;
        while (bits >= 5) { out.append(ALPHABET.charAt((buf >>> (bits - 5)) & 31)); bits -= 5; } }
      if (bits > 0) out.append(ALPHABET.charAt((buf << (5 - bits)) & 31));
      return out.toString(); }
    private static byte[] decode32(String s) {
      int outLen = s.length() * 5 / 8;
      byte[] out = new byte[outLen];
      int buf = 0, bits = 0, idx = 0;
      for (char c : s.toCharArray()) {
        int v = ALPHABET.indexOf(c);
        if (v < 0) throw new IllegalArgumentException("bad base32 char");
        buf = (buf << 5) | v; bits += 5;
        if (bits >= 8 && idx < outLen) { out[idx++] = (byte) (buf >>> (bits - 8)); bits -= 8; } }
      return out; } }
}
