package com.ac.security;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public class Argon2idHasherTest {
  private final Argon2idHasher h = new Argon2idHasher(8192, 2, 1); // 测试降参加速
  @Test void hashThenVerifyOk() {
    String enc = h.hash("Btj-Strong-Pw#2026");
    assertTrue(h.verify("Btj-Strong-Pw#2026", enc)); }
  @Test void wrongPasswordFails() {
    String enc = h.hash("correct-horse");
    assertFalse(h.verify("wrong-battery", enc)); }
  @Test void saltMakesUniqueHashes() {
    assertNotEquals(h.hash("same"), h.hash("same")); }
  @Test void formatIsParsable() {
    assertTrue(h.hash("x").startsWith("$argon2id$v=19$m=")); }
  @Test void malformedEncodedFails() {
    assertFalse(h.verify("x", "not-a-hash"));
    assertFalse(h.verify("x", "$argon2id$v=19$m=8,t=2,p=1$!!!$!!!")); }
  @Test void tamperedHashFails() {
    String enc = h.hash("password");
    int dollar = enc.lastIndexOf('$');
    String repl = enc.charAt(dollar + 1) == 'A' ? "B" : "A";
    String tampered = enc.substring(0, dollar + 1) + repl + enc.substring(dollar + 2);
    assertNotEquals(enc, tampered);
    assertFalse(h.verify("password", tampered)); }
}
