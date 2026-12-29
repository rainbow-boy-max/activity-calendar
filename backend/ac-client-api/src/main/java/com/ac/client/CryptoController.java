package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.crypto.Sm2Envelope;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** SM2 信封：前端拉当日公钥加密高敏字段后提交，CF 边缘只见密文（08 §2.3 的 P0 前置） */
@RestController
@RequestMapping("/api/c/crypto")
public class CryptoController {
  private final Sm2Envelope sm2;
  public CryptoController(Sm2Envelope sm2) { this.sm2 = sm2; }
  @GetMapping("/bootstrap")
  public ApiResponse<Map<String,Object>> bootstrap() {
    Sm2Envelope.KeyPair kp = sm2.keyOfDay(LocalDate.now());
    long expAt = LocalDate.now().plusDays(1).atStartOfDay().toEpochSecond(java.time.ZoneOffset.UTC);
    return ApiResponse.ok(Map.of("publicKeyHex", kp.publicKeyHex(), "curve", "sm2p256v1", "expAt", expAt)); }
  /** 自证：解密信封但绝不回显明文——只回 SHA-256 前 16 hex 与长度 */
  @PostMapping("/verify-envelope")
  public ApiResponse<Map<String,Object>> verify(@RequestBody Map<String,String> body) {
    try {
      Sm2Envelope.KeyPair kp = sm2.keyOfDay(LocalDate.now());
      byte[] plain = sm2.decrypt(body.get("cipher"), kp.privateKey());
      byte[] digest = MessageDigest.getInstance("SHA-256").digest(plain);
      String sha = java.util.HexFormat.of().formatHex(digest);
      return ApiResponse.ok(Map.of("sha256Prefix", sha.substring(0, 16), "bytes", plain.length));
    } catch (Exception e) {
      return ApiResponse.fail(1001, "信封无效"); } }
}
