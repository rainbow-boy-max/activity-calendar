package com.ac.crypto;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class BcSmCipherProvider implements CipherProvider {
  static { if (Security.getProvider("BC") == null) Security.addProvider(new BouncyCastleProvider()); }
  private static final int KEY_VERSION = 1;
  private static final int GCM_TAG_BITS = 128;
  private final byte[] kek;
  private final SecureRandom rnd = new SecureRandom();
  public BcSmCipherProvider(byte[] kek) {
    if (kek == null || kek.length < 16) throw new IllegalArgumentException("kek must be at least 16 bytes");
    this.kek = kek.clone();
  }
  public static BcSmCipherProvider fromBase64(String b64) { return new BcSmCipherProvider(Base64.getDecoder().decode(b64)); }
  // SM4 只接受 128 位密钥：取 SM3(kek|context) 前 16 字节作为按域派生的 DEK
  private byte[] dek(String context) { return java.util.Arrays.copyOf(sm3raw((context + "|dek|v" + KEY_VERSION).getBytes(StandardCharsets.UTF_8)), 16); }
  private byte[] sm3raw(byte[] data) { try { MessageDigest md = MessageDigest.getInstance("SM3", "BC"); return md.digest(data); } catch (Exception e) { throw new CryptoException("sm3 failed", e); } }
  @Override public String digest(byte[] data) { return hex(sm3raw(data)); }
  @Override public int currentKeyVersion() { return KEY_VERSION; }
  @Override public String seal(byte[] plain, String context) {
    try {
      byte[] iv = new byte[12]; rnd.nextBytes(iv);
      javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("SM4/GCM/NoPadding", "BC");
      c.init(javax.crypto.Cipher.ENCRYPT_MODE, new SecretKeySpec(dek(context), "SM4"), new GCMParameterSpec(GCM_TAG_BITS, iv));
      c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
      byte[] ct = c.doFinal(plain);
      return "sm4gcm.v" + KEY_VERSION + "." + Base64.getEncoder().encodeToString(iv) + "." + Base64.getEncoder().encodeToString(ct);
    } catch (CryptoException e) { throw e; } catch (Exception e) { throw new CryptoException("seal failed", e); }
  }
  @Override public byte[] open(String envelope, String context) {
    try {
      String[] p = envelope.split("\\.");
      if (p.length != 4 || !p[0].equals("sm4gcm")) throw new CryptoException("bad envelope");
      byte[] iv = Base64.getDecoder().decode(p[2]);
      byte[] ct = Base64.getDecoder().decode(p[3]);
      javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("SM4/GCM/NoPadding", "BC");
      c.init(javax.crypto.Cipher.DECRYPT_MODE, new SecretKeySpec(dek(context), "SM4"), new GCMParameterSpec(GCM_TAG_BITS, iv));
      c.updateAAD(context.getBytes(StandardCharsets.UTF_8));
      return c.doFinal(ct);
    } catch (CryptoException e) { throw e; } catch (Exception e) { throw new CryptoException("open failed", e); }
  }
  @Override public String blindIndex(String normalized) {
    String seed = "bidx|" + new String(kek, StandardCharsets.ISO_8859_1) + "|" + normalized;
    return hex(java.util.Arrays.copyOfRange(sm3raw(seed.getBytes(StandardCharsets.UTF_8)), 0, 16));
  }
  private static String hex(byte[] b) { StringBuilder s = new StringBuilder(b.length*2); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
