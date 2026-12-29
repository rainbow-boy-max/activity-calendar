package com.ac.security;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
public class JwtServiceTest {
  private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
  @Test void roundTrip() {
    JwtService j = new JwtService(KEY, 600);
    String t = j.issue("u1", "SYS_ADMIN", "b", 1);
    JwtService.Claims c = j.parse(t, "b");
    assertEquals("u1", c.sub); assertEquals("SYS_ADMIN", c.role); assertEquals(1, c.tv);
    assertNotNull(c.jti); }
  @Test void expiredRejected() {
    JwtService j = new JwtService(KEY, -1);
    String t = j.issue("u", "AUD_ADMIN", "b", 1);
    assertThrows(JwtException.class, () -> j.parse(t, "b")); }
  @Test void tamperedSignatureRejected() {
    JwtService j = new JwtService(KEY, 600);
    String t = j.issue("u", "AUD_ADMIN", "b", 1);
    String[] p = t.split("\\.");
    String bad = p[0] + "." + p[1] + ".AAAA" + p[2].substring(4);
    assertThrows(JwtException.class, () -> j.parse(bad, "b")); }
  @Test void wrongAudienceRejected() {
    JwtService j = new JwtService(KEY, 600);
    String admin = j.issue("u", "SYS_ADMIN", "b", 1);
    assertThrows(JwtException.class, () -> j.parse(admin, "c")); }
  @Test void keyMismatchRejected() {
    String t = new JwtService(KEY, 600).issue("u", "SYS_ADMIN", "b", 1);
    String other = Base64.getEncoder().encodeToString("different-key-material-2026".getBytes());
    assertThrows(JwtException.class, () -> new JwtService(other, 600).parse(t, "b")); }

  @Test void customTtlWorks() {
    long now = System.currentTimeMillis() / 1000;
    JwtService j = new JwtService(KEY, 600);
    String tok = j.issue("u1", "C_USER", "c", 1, false, false, 86400);
    JwtService.Claims c = j.parse(tok, "c");
    assertEquals(86400, c.exp - now, 5);
  }
}
