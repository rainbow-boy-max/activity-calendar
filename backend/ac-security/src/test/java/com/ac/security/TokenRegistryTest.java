package com.ac.security;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public class TokenRegistryTest {
  @Test void defaultVersionIsOne() {
    TokenRegistry r = new TokenRegistry.InMemory();
    assertEquals(1, r.tokenVersion("u1")); }
  @Test void bumpInvalidatesOldTokens() {
    TokenRegistry r = new TokenRegistry.InMemory();
    long old = r.tokenVersion("u1");
    r.bumpVersion("u1");
    assertTrue(r.tokenVersion("u1") > old); }
  @Test void revokeThenCheck() {
    TokenRegistry r = new TokenRegistry.InMemory();
    r.revoke("jti-1");
    assertTrue(r.revoked("jti-1"));
    assertFalse(r.revoked("jti-2"));
    assertFalse(r.revoked(null)); }
  @Test void bumpIsPerUser() {
    TokenRegistry r = new TokenRegistry.InMemory();
    r.bumpVersion("u1");
    assertEquals(1, r.tokenVersion("u2")); }
}
