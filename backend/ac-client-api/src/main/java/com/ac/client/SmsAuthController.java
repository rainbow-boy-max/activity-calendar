package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.BcSmCipherProvider;
import com.ac.crypto.CipherProvider;
import com.ac.security.*;
import com.ac.common.Masking;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.*;

/** M1 的短信通道 mock（运营商签名报备后接真实通道）：验证码只存哈希，手机号只存密文 */
@RestController
@RequestMapping("/api/c/auth")
public class SmsAuthController {
  private final CipherProvider cipher;
  private final JwtService jwt;
  private final TokenRegistry registry;
  private final LockoutService lockout;
  private final ClientAuthTtl cTtl;
  private final SecureRandom rnd = new SecureRandom();
  record SmsCode(String codeHash, long expAt) {}
  record Session(String phoneEnc, String phoneBidx) {}
  private final Map<String, SmsCode> pending = new ConcurrentHashMap<>();
  private final Map<String, Long> sendRate = new ConcurrentHashMap<>(); // phoneBidx -> lastSendMs
  private final Map<String, Session> sessions = new ConcurrentHashMap<>(); // token -> session
  public SmsAuthController(CipherProvider cipher, JwtService jwt, TokenRegistry registry, LockoutService lockout, ClientAuthTtl cTtl) {
    this.cipher = cipher; this.jwt = jwt; this.registry = registry; this.lockout = lockout; this.cTtl = cTtl; }
  @PostMapping("/sms/send")
  public ApiResponse<Object> send(@RequestBody Map<String,String> body, @RequestHeader(value="X-Forwarded-For", required=false) String xff) {
    String phone = body.get("phone");
    if (phone == null || !phone.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "参数不合规");
    String bidx = cipher.blindIndex(phone);
    Long last = sendRate.get(bidx);
    if (last != null && System.currentTimeMillis() - last < 60_000) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "发送过频");
    String code = String.format("%06d", rnd.nextInt(1_000_000));
    pending.put(bidx, new SmsCode(cipher.digest(code.getBytes()), System.currentTimeMillis() + 300_000));
    sendRate.put(bidx, System.currentTimeMillis());
    return ApiResponse.ok(Map.of("mockCode", code, "note", "M1 mock 通道：真实短信需签名报备后接入")); }
  @PostMapping("/sms/verify")
  public ApiResponse<Map<String,Object>> verify(@RequestBody Map<String,String> body, @RequestHeader(value="X-Forwarded-For", required=false) String xff) {
    String phone = body.get("phone");
    if (phone == null || !phone.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "参数不合规");
    String bidx = cipher.blindIndex(phone);
    if (lockout.isLocked(bidx)) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "已锁定");
    SmsCode sc = pending.get(bidx);
    boolean ok = sc != null && System.currentTimeMillis() < sc.expAt()
        && cipher.digest(body.get("code") == null ? new byte[0] : body.get("code").getBytes()).equals(sc.codeHash());
    if (!ok) { lockout.recordFail(bidx); return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "验证码错误"); }
    lockout.reset(bidx); pending.remove(bidx);
    String enc = cipher.seal(phone.getBytes(), "c.phone");
    String token = jwt.issue(bidx, "C_USER", "c", registry.tokenVersion(bidx), false, false, cTtl.cTtlSeconds());
    sessions.put(token, new Session(enc, bidx));
    return ApiResponse.ok(Map.of("token", token)); }
  @GetMapping("/me")
  public ApiResponse<Map<String,Object>> me(@RequestHeader(value="Authorization", required=false) String auth) {
    if (auth == null || !auth.startsWith("Bearer ")) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    Session s = sessions.get(auth.substring(7));
    if (s == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    String phone = new String(cipher.open(s.phoneEnc(), "c.phone")); // 解密后立即掩码，明文不出方法
    return ApiResponse.ok(Map.of("phone", Masking.phone(phone))); }
}
