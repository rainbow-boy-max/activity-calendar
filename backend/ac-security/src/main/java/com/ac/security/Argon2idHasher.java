package com.ac.security;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import java.security.SecureRandom;
import java.util.Base64;

/** 口令散列：Argon2id（等保三级：口令不得可逆存储）。默认 m=32MB,t=3,p=1 */
public class Argon2idHasher {
  private final int memoryKb; private final int iterations; private final int parallelism;
  private final SecureRandom rnd = new SecureRandom();
  public Argon2idHasher() { this(32768, 3, 1); }
  public Argon2idHasher(int memoryKb, int iterations, int parallelism) {
    this.memoryKb = memoryKb; this.iterations = iterations; this.parallelism = parallelism; }
  public String hash(String password) {
    byte[] salt = new byte[16]; rnd.nextBytes(salt);
    byte[] out = new byte[32];
    Argon2Parameters p = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
      .withSalt(salt).withParallelism(parallelism).withMemoryAsKB(memoryKb)
      .withIterations(iterations).build();
    Argon2BytesGenerator g = new Argon2BytesGenerator(); g.init(p); g.generateBytes(password.toCharArray(), out, 0, out.length);
    return "$argon2id$v=19$m=" + memoryKb + ",t=" + iterations + ",p=" + parallelism
      + "$" + Base64.getEncoder().withoutPadding().encodeToString(salt)
      + "$" + Base64.getEncoder().withoutPadding().encodeToString(out);
  }
  public boolean verify(String password, String encoded) {
    try {
      String[] parts = encoded.split("\\$");
      if (parts.length != 6 || !parts[1].equals("argon2id")) return false;
      int m = Integer.parseInt(parts[3].split(",")[0].substring(2));
      int t = Integer.parseInt(parts[3].split(",")[1].substring(2));
      int pr = Integer.parseInt(parts[3].split(",")[2].substring(2));
      byte[] salt = Base64.getDecoder().decode(parts[4]);
      byte[] expect = Base64.getDecoder().decode(parts[5]);
      byte[] out = new byte[expect.length];
      Argon2Parameters p = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withSalt(salt).withParallelism(pr).withMemoryAsKB(m).withIterations(t).build();
      Argon2BytesGenerator g = new Argon2BytesGenerator(); g.init(p); g.generateBytes(password.toCharArray(), out, 0, out.length);
      return constantEquals(out, expect);
    } catch (Exception e) { return false; }
  }
  static boolean constantEquals(byte[] a, byte[] b) {
    if (a.length != b.length) return false; int r = 0;
    for (int i = 0; i < a.length; i++) r |= a[i] ^ b[i]; return r == 0; }
}
