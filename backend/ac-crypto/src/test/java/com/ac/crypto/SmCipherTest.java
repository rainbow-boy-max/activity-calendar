package com.ac.crypto;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
public class SmCipherTest {
  private final BcSmCipherProvider p = BcSmCipherProvider.fromBase64(Base64.getEncoder().encodeToString(new byte[32]));
  @Test void roundTrip() { String e = p.seal("身份证110101199001011234".getBytes(StandardCharsets.UTF_8), "reg.idcard"); assertEquals("身份证110101199001011234", new String(p.open(e, "reg.idcard"), StandardCharsets.UTF_8)); }
  @Test void wrongContextFails() { String e = p.seal("x".getBytes(), "reg.idcard"); assertThrows(CryptoException.class, () -> p.open(e, "reg.phone")); }
  @Test void tamperFails() { String e = p.seal("secret".getBytes(), "reg.name"); String[] parts = e.split("\\."); byte[] ct = Base64.getDecoder().decode(parts[3]); ct[0] ^= 1; String bad = parts[0]+"."+parts[1]+"."+parts[2]+"."+Base64.getEncoder().encodeToString(ct); assertThrows(CryptoException.class, () -> p.open(bad, "reg.name")); }
  @Test void blindIndexStable() { assertEquals(p.blindIndex("13800008000"), p.blindIndex("13800008000")); assertNotEquals(p.blindIndex("13800008000"), p.blindIndex("13800008001")); }
}
