package com.ac.crypto;
import org.bouncycastle.crypto.CryptoException;
import org.bouncycastle.crypto.engines.SM2Engine;
import org.bouncycastle.crypto.generators.ECKeyPairGenerator;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECKeyGenerationParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.asn1.gm.GMNamedCurves;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.math.ec.ECPoint;
import java.math.BigInteger;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;

/** SM2 信封（C1C3C2）：浏览器端用公钥加密高敏字段，服务端解密。
 *  公钥输出为 04||X||Y 的 hex（与 sm-crypto JS 互通）；密文 Base64。 */
public class Sm2Envelope {
  private static final X9ECParameters CURVE = GMNamedCurves.getByName("sm2p256v1");
  private static final ECDomainParameters DOMAIN =
      new ECDomainParameters(CURVE.getCurve(), CURVE.getG(), CURVE.getN());
  private final SecureRandom rnd = new SecureRandom();
  private volatile KeyPair current;
  private volatile LocalDate currentDay;
  public record KeyPair(byte[] privateKey, byte[] publicKey, String publicKeyHex, LocalDate day) {}
  /** 当日密钥对，跨天自动轮换 */
  public synchronized KeyPair keyOfDay(LocalDate day) {
    if (current == null || !day.equals(currentDay)) {
      ECKeyPairGenerator g = new ECKeyPairGenerator();
      g.init(new ECKeyGenerationParameters(DOMAIN, rnd));
      org.bouncycastle.crypto.AsymmetricCipherKeyPair kp = g.generateKeyPair();
      ECPrivateKeyParameters priv = (ECPrivateKeyParameters) kp.getPrivate();
      ECPublicKeyParameters pub = (ECPublicKeyParameters) kp.getPublic();
      byte[] pubUncompressed = pub.getQ().getEncoded(false);
      current = new KeyPair(trim(priv.getD()), pubUncompressed, hex(pubUncompressed), day);
      currentDay = day; }
    return current; }
  /** 服务端模拟客户端加密（真实前端用 sm-crypto JS）——用于自证解密可用 */
  public String encrypt(byte[] plain, byte[] publicKeyUncompressed) {
    ECPoint q = CURVE.getCurve().decodePoint(publicKeyUncompressed);
    SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
    engine.init(true, new org.bouncycastle.crypto.params.ParametersWithRandom(
        new ECPublicKeyParameters(q, DOMAIN), rnd));
    try { return Base64.getEncoder().encodeToString(engine.processBlock(plain, 0, plain.length)); }
    catch (CryptoException e) { throw new IllegalStateException(e); } }
  public byte[] decrypt(String base64Ciphertext, byte[] privateKey) {
    SM2Engine engine = new SM2Engine(SM2Engine.Mode.C1C3C2);
    engine.init(false, new ECPrivateKeyParameters(new BigInteger(1, privateKey), DOMAIN));
    byte[] ct = Base64.getDecoder().decode(base64Ciphertext);
    try { return engine.processBlock(ct, 0, ct.length); }
    catch (CryptoException e) { throw new IllegalStateException("decrypt failed", e); } }
  private static byte[] trim(BigInteger d) {
    byte[] b = d.toByteArray();
    if (b.length == 33) { byte[] t = new byte[32]; System.arraycopy(b, 1, t, 0, 32); return t; }
    return b; }
  private static String hex(byte[] b) { StringBuilder s = new StringBuilder(b.length * 2);
    for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
}
