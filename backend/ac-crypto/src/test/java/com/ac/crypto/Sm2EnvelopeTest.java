package com.ac.crypto;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
public class Sm2EnvelopeTest {
  private final Sm2Envelope env = new Sm2Envelope();
  @Test void roundTrip() {
    Sm2Envelope.KeyPair kp = env.keyOfDay(LocalDate.of(2026, 12, 28));
    String secret = "身份证110101199001011234";
    String ct = env.encrypt(secret.getBytes(StandardCharsets.UTF_8), kp.publicKey());
    assertEquals(secret, new String(env.decrypt(ct, kp.privateKey()), StandardCharsets.UTF_8)); }
  @Test void publicKeyIsUncompressedPointHex() {
    Sm2Envelope.KeyPair kp = env.keyOfDay(LocalDate.of(2026, 12, 28));
    assertEquals(130, kp.publicKeyHex().length(), "04||X||Y = 65 字节 = 130 hex");
    assertTrue(kp.publicKeyHex().startsWith("04")); }
  @Test void ciphertextIsRandomized() {
    Sm2Envelope.KeyPair kp = env.keyOfDay(LocalDate.of(2026, 12, 28));
    byte[] m = "same".getBytes(StandardCharsets.UTF_8);
    assertNotEquals(env.encrypt(m, kp.publicKey()), env.encrypt(m, kp.publicKey())); }
  @Test void decryptWithWrongKeyFails() {
    Sm2Envelope.KeyPair a = env.keyOfDay(LocalDate.of(2026, 12, 28));
    Sm2Envelope.KeyPair b = env.keyOfDay(LocalDate.of(2026, 12, 29));
    String ct = env.encrypt("x".getBytes(StandardCharsets.UTF_8), a.publicKey());
    assertThrows(Exception.class, () -> env.decrypt(ct, b.privateKey())); }
  @Test void tamperedCiphertextFails() {
    Sm2Envelope.KeyPair kp = env.keyOfDay(LocalDate.of(2026, 12, 28));
    String ct = env.encrypt("secret".getBytes(StandardCharsets.UTF_8), kp.publicKey());
    byte[] raw = java.util.Base64.getDecoder().decode(ct);
    raw[raw.length - 1] ^= 1;
    String bad = java.util.Base64.getEncoder().encodeToString(raw);
    assertThrows(Exception.class, () -> env.decrypt(bad, kp.privateKey())); }
  @Test void keyRotationAcrossDays() {
    Sm2Envelope.KeyPair d1 = env.keyOfDay(LocalDate.of(2026, 12, 28));
    Sm2Envelope.KeyPair d2 = env.keyOfDay(LocalDate.of(2026, 12, 29));
    assertNotEquals(d1.publicKeyHex(), d2.publicKeyHex(), "跨天必须轮换密钥对"); }
}
