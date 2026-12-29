package com.ac.security;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
public class TotpTest {
  private static final Totp TOTP = new Totp(1);
  private static final Totp.Base32Key RFC_SECRET =
      new Totp.Base32Key("12345678901234567890".getBytes()); // RFC 6238 附录 B 的 ASCII 密钥
  @Test void rfc6238Vectors() {
    assertEquals("287082", TOTP.generate(RFC_SECRET, 59L));
    assertEquals("081804", TOTP.generate(RFC_SECRET, 1111111109L));
    assertEquals("050471", TOTP.generate(RFC_SECRET, 1111111111L));
    assertEquals("005924", TOTP.generate(RFC_SECRET, 1234567890L));
    assertEquals("279037", TOTP.generate(RFC_SECRET, 2000000000L));
    assertEquals("353130", TOTP.generate(RFC_SECRET, 20000000000L)); }
  @Test void verifyAcceptsCurrentAndAdjacent() {
    long now = System.currentTimeMillis() / 1000 / 30 * 30;
    assertTrue(TOTP.verify(RFC_SECRET, TOTP.generate(RFC_SECRET, now), now));
    assertTrue(TOTP.verify(RFC_SECRET, TOTP.generate(RFC_SECRET, now - 30), now));
    assertTrue(TOTP.verify(RFC_SECRET, TOTP.generate(RFC_SECRET, now + 30), now)); }
  @Test void verifyRejectsFarFutureAndPast() {
    long now = System.currentTimeMillis() / 1000;
    assertFalse(TOTP.verify(RFC_SECRET, TOTP.generate(RFC_SECRET, now - 90), now));
    assertFalse(TOTP.verify(RFC_SECRET, TOTP.generate(RFC_SECRET, now + 90), now)); }
  @Test void verifyRejectsGarbage() {
    long now = System.currentTimeMillis() / 1000;
    assertFalse(TOTP.verify(RFC_SECRET, null, now));
    assertFalse(TOTP.verify(RFC_SECRET, "abc123", now));
    assertFalse(TOTP.verify(RFC_SECRET, "12345", now)); }
  @Test void base32RoundTrip() {
    String b32 = "MFRGGZDFMZTWQ2LK";
    assertEquals(b32, Totp.Base32Key.fromBase32(b32).toBase32()); }
}
