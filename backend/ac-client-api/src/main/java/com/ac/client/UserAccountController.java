package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.common.Masking;
import com.ac.crypto.CipherProvider;
import com.ac.domain.AnswerValidator;
import com.ac.security.Argon2idHasher;
import com.ac.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.bind.annotation.*;

/** C 端用户注册登录：手机号或邮箱 + 口令（Argon2id），必须绑定至少一个站点且每站点仅一个站点用户 ID */
@RestController
@RequestMapping("/api/c/account")
public class UserAccountController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final JwtService jwt;
  private final TransactionTemplate tx;
  private final Argon2idHasher hasher = new Argon2idHasher();
  private final ObjectMapper mapper = new ObjectMapper();
  private final ClientAuthTtl cTtl;
  private final VerifyCodeService verifySvc;
  private final ClientLoginGuard loginGuard;
  public UserAccountController(JdbcTemplate db, CipherProvider cipher, JwtService jwt, PlatformTransactionManager tm, ClientAuthTtl cTtl, VerifyCodeService verifySvc, ClientLoginGuard loginGuard) {
    this.db = db; this.cipher = cipher; this.jwt = jwt; this.tx = new TransactionTemplate(tm); this.cTtl = cTtl; this.verifySvc = verifySvc; this.loginGuard = loginGuard; }

  static String passwordRuleError(String pw) {
    if (pw == null || pw.length() < 8) return "登录密码长度至少 8 位";
    int kinds = (pw.matches(".*[A-Z].*") ? 1 : 0) + (pw.matches(".*[a-z].*") ? 1 : 0) + (pw.matches(".*\\d.*") ? 1 : 0) + (pw.matches(".*[^A-Za-z0-9].*") ? 1 : 0);
    if (kinds < 3) return "密码强度不足：大写字母、小写字母、数字、特殊符号至少包含其中 3 类（当前仅 " + kinds + " 类）";
    return null; }

  private String policyVerTag() {
    List<Map<String,Object>> vs = db.queryForList("SELECT policy_key, version FROM sys_policy_doc WHERE policy_key IN ('USER_AGREEMENT','PRIVACY_POLICY')");
    String ua = "1", pp = "1";
    for (Map<String,Object> v : vs) { if ("USER_AGREEMENT".equals(v.get("policy_key"))) ua = String.valueOf(v.get("version")); if ("PRIVACY_POLICY".equals(v.get("policy_key"))) pp = String.valueOf(v.get("version")); }
    return "UA" + ua + "-PP" + pp; }

  private void markConsent(long uid) { db.update("UPDATE c_user SET agreed_terms_at = now(), agreed_policy_ver = ? WHERE id = ?", policyVerTag(), uid); }

  private String newToken(long uid) { return jwt.issue(String.valueOf(uid), "C_USER", "c", 1, false, false, cTtl.cTtlSeconds()); }

  private Map<String,Object> profile(long uid) {
    Map<String,Object> u = db.queryForMap("SELECT id, phone_enc, email_enc, status, created_at, nickname FROM c_user WHERE id = ?", uid);
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("id", String.valueOf(uid));
    m.put("userId", String.valueOf(uid));
    m.put("nickname", u.get("nickname") == null ? "" : String.valueOf(u.get("nickname")));
    String phonePlain = u.get("phone_enc") == null ? "" : new String(cipher.open((String) u.get("phone_enc"), "user.phone"), StandardCharsets.UTF_8);
    String emailPlain = u.get("email_enc") == null ? "" : new String(cipher.open((String) u.get("email_enc"), "user.email"), StandardCharsets.UTF_8);
    m.put("phone", phonePlain.isEmpty() ? "" : Masking.phone(phonePlain));
    m.put("email", emailPlain.isEmpty() ? "" : CAccountSupport.maskEmail(emailPlain));
    m.put("phoneSelf", phonePlain);
    m.put("sites", db.queryForList("SELECT s.id AS site_id, s.name AS site_name, s.site_url, b.external_uid FROM c_user_site b JOIN site_def s ON s.id = b.site_id WHERE b.user_id = ? ORDER BY s.sort, s.id", uid));
    return m; }

  @GetMapping("/reg-form")
  public ApiResponse<Object> regForm() {
    try {
      String schema = db.queryForObject("SELECT schema::text FROM user_reg_form WHERE id = 1", String.class);
      return ApiResponse.ok(Map.of("fields", mapper.readTree(schema).get("fields")));
    } catch (Exception e) { return ApiResponse.ok(Map.of("fields", List.of())); }
  }

  @PostMapping("/register")
  public ApiResponse<Object> register(@RequestBody Map<String,Object> body) {
    String phone = body.get("phone") == null ? "" : String.valueOf(body.get("phone")).trim();
    String email = body.get("email") == null ? "" : String.valueOf(body.get("email")).trim().toLowerCase();
    String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
    if (phone.isEmpty() && email.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "必须通过手机号或邮箱进行注册（至少填写一项）");
    if (!phone.isEmpty() && !phone.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "手机号格式不正确");
    if (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮箱格式不正确");
    String pwErr = passwordRuleError(password);
    if (pwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, pwErr);
    if (body.get("confirmPassword") != null && !password.equals(String.valueOf(body.get("confirmPassword")))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "两次输入的密码不一致");
    if (!Boolean.TRUE.equals(body.get("agreeUser")) || !Boolean.TRUE.equals(body.get("agreePrivacy"))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先阅读并勾选同意《用户服务协议》和《隐私政策》后再注册");

    List<long[]> dummy = new ArrayList<>();
    List<Map<String,String>> binds = new ArrayList<>();
    Set<Long> seenSite = new HashSet<>();
    Object sbObj = body.get("siteBindings");
    if (!(sbObj instanceof List<?> sbList) || sbList.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "注册时必须至少选择一个站点并填写对应站点的用户 ID");
    for (Object item : sbList) {
      if (!(item instanceof Map<?, ?> m)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点绑定格式错误");
      Long siteId;
      try { siteId = Long.valueOf(String.valueOf(m.get("siteId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请选择有效站点"); }
      String extUid = m.get("externalUid") == null ? "" : String.valueOf(m.get("externalUid")).trim();
      if (!seenSite.add(siteId)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "同一个站点只能填写对应的一个用户 ID，请勿重复选择同一站点");
      if (extUid.isEmpty() || extUid.length() > 128) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "所选站点的用户 ID 不能为空（≤128 字符）");
      Integer sc = db.queryForObject("SELECT count(*) FROM site_def WHERE id = ? AND status = 1", Integer.class, siteId);
      if (sc == null || sc == 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "所选站点不存在或已停用");
      Integer dupUid = db.queryForObject("SELECT count(*) FROM c_user_site WHERE site_id = ? AND external_uid = ?", Integer.class, siteId, extUid);
      if (dupUid != null && dupUid > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该站点下此用户 ID 已被其他账号绑定");
      binds.add(Map.of("siteId", siteId.toString(), "siteIdNum", siteId.toString(), "externalUid", extUid)); }

    String pb = phone.isEmpty() ? null : cipher.blindIndex(phone);
    String eb = email.isEmpty() ? null : cipher.blindIndex(email);
    if (pb != null && db.queryForObject("SELECT count(*) FROM c_user WHERE phone_bidx = ?", Long.class, pb) > 0)
      return ApiResponse.fail(ErrorCode.DUPLICATE.code, "该手机号已注册，请直接登录");
    if (eb != null && db.queryForObject("SELECT count(*) FROM c_user WHERE email_bidx = ?", Long.class, eb) > 0)
      return ApiResponse.fail(ErrorCode.DUPLICATE.code, "该邮箱已注册，请直接登录");

    Map<String,String> extra = CAccountSupport.stringMap(body.get("extra"));
    String extraSchema = db.queryForObject("SELECT schema::text FROM user_reg_form WHERE id = 1", String.class);
    List<String> errs = new AnswerValidator().validate(extraSchema, extra);
    if (!errs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, String.join("; ", errs));

    if (verifySvc.isRegNeedCode()) {
      Object cv = body.get("code"), ct = body.get("codeTarget");
      String ctS = ct == null ? "" : String.valueOf(ct).trim().toLowerCase();
      if (cv == null || ct == null || (ctS.isEmpty() || (!ctS.equals(phone) && !ctS.equals(email))))
        return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "请先向您本次填写的手机号或邮箱获取注册验证码");
      try { verifySvc.verifyAndConsume("REGISTER", ctS, String.valueOf(cv)); }
      catch (BizException be) { return ApiResponse.fail(be.code, be.getMessage()); } }
    final String fp = phone, fe = email, fb = pb, feb = eb;
    try {
      Long uid = tx.execute(st -> {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        String extraJson;
        try { extraJson = mapper.writeValueAsString(extra); } catch (Exception e) { extraJson = "{}"; }
        db.update("INSERT INTO c_user(id, phone_enc, phone_bidx, email_enc, email_bidx, password_hash, extra_enc, status) VALUES (?,?,?,?,?,?,?,1)",
            id, fp.isEmpty() ? null : cipher.seal(fp.getBytes(StandardCharsets.UTF_8), "user.phone"), fb,
            fe.isEmpty() ? null : cipher.seal(fe.getBytes(StandardCharsets.UTF_8), "user.email"), feb,
            hasher.hash(password), cipher.seal(extraJson.getBytes(StandardCharsets.UTF_8), "user.extra"));
        for (Map<String,String> b : binds)
          db.update("INSERT INTO c_user_site(user_id, site_id, external_uid) VALUES (?,?,?)", id, Long.valueOf(b.get("siteId")), b.get("externalUid"));
        markConsent(id);
        return id; });
      return ApiResponse.ok(Map.of("token", newToken(uid), "profile", profile(uid)));
    } catch (DataIntegrityViolationException e) {
      return ApiResponse.fail(ErrorCode.DUPLICATE.code, "绑定冲突：同一站点只能绑定一个用户 ID，或该手机号/邮箱/站点 ID 已被使用"); } }

  @PostMapping("/login")
  public ApiResponse<Object> login(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (!verifySvc.isLoginPwdEnabled()) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "密码登录方式已关闭，请使用验证码登录");
    String idf = body.get("identifier") == null ? "" : String.valueOf(body.get("identifier")).trim();
    String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
    if (idf.isEmpty() || password.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入手机号或邮箱及密码");
    if (!Boolean.TRUE.equals(body.get("agreeUser")) || !Boolean.TRUE.equals(body.get("agreePrivacy"))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先阅读并勾选同意《用户服务协议》和《隐私政策》后再登录");
    String norm = idf.contains("@") ? idf.toLowerCase() : idf;
    String ip = ClientLoginGuard.clientIp(req);
    long locked = loginGuard.lockedSeconds("c_pwd", norm, ip);
    if (locked > 0) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "登录尝试过于频繁，请 " + Math.max(1, (locked + 59) / 60) + " 分钟后再试");
    String bidx = cipher.blindIndex(norm);
    List<Map<String,Object>> rs = db.queryForList("SELECT id, password_hash, status FROM c_user WHERE phone_bidx = ? OR email_bidx = ?", bidx, bidx);
    if (rs.isEmpty()) {
      loginGuard.fail("c_pwd", norm, ip);
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "手机号/邮箱或密码错误"); }
    Map<String,Object> u = rs.get(0);
    long uid = ((Number) u.get("id")).longValue();
    if (!hasher.verify(password, String.valueOf(u.get("password_hash")))) {
      loginGuard.fail("c_pwd", norm, ip);
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "手机号/邮箱或密码错误"); }
    if (verifySvc.isLoginNeedCode()) {
      try { verifySvc.verifyAndConsume("LOGIN", norm, body.get("code") == null ? null : String.valueOf(body.get("code"))); }
      catch (BizException be) { loginGuard.fail("c_pwd", norm, ip); return ApiResponse.fail(be.code, be.getMessage()); } }
    if (((Number) u.get("status")).intValue() != 1) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "该账号已被停用，请联系管理员");
    loginGuard.success("c_pwd", norm);
    markConsent(uid);
    return ApiResponse.ok(Map.of("token", newToken(uid), "profile", profile(uid))); }

  /** 验证码登录：邮箱 + 邮箱验证码 / 手机号 + 短信验证码 */
  @PostMapping("/login-code")
  public ApiResponse<Object> loginByCode(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (!verifySvc.isLoginCodeEnabled()) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "验证码登录方式已关闭，请使用密码登录");
    String idf = body.get("identifier") == null ? (body.get("target") == null ? "" : String.valueOf(body.get("target")).trim()) : String.valueOf(body.get("identifier")).trim();
    String code = body.get("code") == null ? "" : String.valueOf(body.get("code")).trim();
    if (idf.isEmpty() || code.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入手机号或邮箱及验证码");
    boolean isEmail = idf.contains("@");
    String norm = isEmail ? idf.toLowerCase() : idf;
    if (isEmail) { if (!norm.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "邮箱格式不正确"); }
    else if (!norm.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "手机号格式不正确");
    if (!Boolean.TRUE.equals(body.get("agreeUser")) || !Boolean.TRUE.equals(body.get("agreePrivacy")))
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请先阅读并勾选同意《用户服务协议》和《隐私政策》后再登录");
    String ip = ClientLoginGuard.clientIp(req);
    long locked = loginGuard.lockedSeconds("c_code", norm, ip);
    if (locked > 0) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "验证码登录尝试过于频繁，请 " + Math.max(1, (locked + 59) / 60) + " 分钟后再试");
    String bidx = cipher.blindIndex(norm);
    List<Map<String,Object>> rs = db.queryForList("SELECT id, status FROM c_user WHERE phone_bidx = ? OR email_bidx = ?", bidx, bidx);
    if (rs.isEmpty()) { loginGuard.fail("c_code", norm, ip); return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "验证码错误或已失效，请重新获取"); }
    try { verifySvc.verifyAndConsume("LOGIN", norm, code); }
    catch (BizException be) { loginGuard.fail("c_code", norm, ip); return ApiResponse.fail(be.code, be.getMessage()); }
    Map<String,Object> u = rs.get(0);
    if (((Number) u.get("status")).intValue() != 1) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "该账号已被停用，请联系管理员");
    loginGuard.success("c_code", norm);
    long uid = ((Number) u.get("id")).longValue();
    markConsent(uid);
    return ApiResponse.ok(Map.of("token", newToken(uid), "profile", profile(uid))); }

  /** 个人中心：修改昵称（0-24 字，空串表示清空） */
  @PostMapping("/nickname")
  public ApiResponse<Object> updateNickname(@RequestHeader(value="Authorization", required=false) String auth, @RequestBody Map<String,Object> body) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    String nick = body.get("nickname") == null ? "" : String.valueOf(body.get("nickname")).trim();
    if (nick.length() > 24) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "昵称最多 24 个字");
    db.update("UPDATE c_user SET nickname = ?, updated_at = now() WHERE id = ?", nick, uid);
    return ApiResponse.ok(profile(uid)); }

  /** 个人中心：绑定/更换另一个联系方式（需验证当前登录密码） */
  @PostMapping("/bind-contact")
  public ApiResponse<Object> bindContact(@RequestHeader(value="Authorization", required=false) String auth, @RequestBody Map<String,Object> body) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    String type = body.get("type") == null ? "" : String.valueOf(body.get("type")).trim().toLowerCase();
    String value = body.get("value") == null ? "" : String.valueOf(body.get("value")).trim();
    String password = body.get("password") == null ? "" : String.valueOf(body.get("password"));
    if (!"phone".equals(type) && !"email".equals(type)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "绑定类型仅支持手机号或邮箱");
    boolean isPhone = "phone".equals(type);
    if (isPhone) { if (!value.matches("1\\d{10}")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入正确的 11 位手机号"); }
    else { value = value.toLowerCase(); if (!value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入正确的邮箱地址"); }
    if (password.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入当前登录密码以确认身份");
    List<String> hs = db.queryForList("SELECT password_hash FROM c_user WHERE id = ?", String.class, uid);
    if (hs.isEmpty() || !hasher.verify(password, hs.get(0))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "当前登录密码不正确");
    String bidx = cipher.blindIndex(value);
    String col = isPhone ? "phone_bidx" : "email_bidx";
    Long dup = db.queryForObject("SELECT count(*) FROM c_user WHERE " + col + " = ? AND id <> ?", Long.class, bidx, uid);
    if (dup != null && dup > 0) return ApiResponse.fail(ErrorCode.DUPLICATE.code, (isPhone ? "该手机号" : "该邮箱") + "已被其他账号绑定，请更换后重试");
    String encCol = isPhone ? "phone_enc" : "email_enc";
    String key = isPhone ? "user.phone" : "user.email";
    String enc = cipher.seal(value.getBytes(StandardCharsets.UTF_8), key);
    db.update("UPDATE c_user SET " + encCol + " = ?, " + col + " = ?, updated_at = now() WHERE id = ?", enc, bidx, uid);
    return ApiResponse.ok(profile(uid)); }

  @GetMapping("/me")
  public ApiResponse<Object> me(@RequestHeader(value="Authorization", required=false) String auth) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    return ApiResponse.ok(profile(uid)); }

  @PostMapping("/sites")
  public ApiResponse<Object> addSite(@RequestHeader(value="Authorization", required=false) String auth, @RequestBody Map<String,Object> body) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    long siteId;
    try { siteId = Long.parseLong(String.valueOf(body.get("siteId"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请选择站点"); }
    String extUid = body.get("externalUid") == null ? "" : String.valueOf(body.get("externalUid")).trim();
    if (extUid.isEmpty() || extUid.length() > 128) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点用户 ID 不能为空");
    Integer exist = db.queryForObject("SELECT count(*) FROM c_user_site WHERE user_id = ? AND site_id = ?", Integer.class, uid, siteId);
    if (exist != null && exist > 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "您已绑定过该站点（每个站点只能绑定一个用户 ID），不可重复添加");
    Integer sc = db.queryForObject("SELECT count(*) FROM site_def WHERE id = ? AND status = 1", Integer.class, siteId);
    if (sc == null || sc == 0) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "站点不存在或已停用");
    try { db.update("INSERT INTO c_user_site(user_id, site_id, external_uid) VALUES (?,?,?)", uid, siteId, extUid); }
    catch (DataIntegrityViolationException e) { return ApiResponse.fail(ErrorCode.DUPLICATE.code, "该站点用户 ID 已被其他账号绑定"); }
    return ApiResponse.ok(profile(uid)); }

  @PostMapping("/change-password")
  public ApiResponse<Object> changePassword(@RequestHeader(value="Authorization", required=false) String auth, @RequestBody Map<String,Object> body) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    String oldPw = body.get("oldPassword") == null ? "" : String.valueOf(body.get("oldPassword"));
    String newPw = body.get("newPassword") == null ? "" : String.valueOf(body.get("newPassword"));
    String confirm = body.get("confirmPassword") == null ? "" : String.valueOf(body.get("confirmPassword"));
    if (oldPw.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入当前登录密码");
    String pwErr = passwordRuleError(newPw);
    if (pwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "新密码不符合要求：" + pwErr);
    if (!newPw.equals(confirm)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "两次输入的新密码不一致");
    if (oldPw.equals(newPw)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "新密码不能与当前密码相同");
    List<String> hs = db.queryForList("SELECT password_hash FROM c_user WHERE id = ?", String.class, uid);
    if (hs.isEmpty() || !hasher.verify(oldPw, hs.get(0))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "当前登录密码不正确");
    db.update("UPDATE c_user SET password_hash = ?, updated_at = now() WHERE id = ?", hasher.hash(newPw), uid);
    return ApiResponse.ok(Map.of("changed", true, "message", "登录密码已修改，下次登录请使用新密码")); }

  @PostMapping("/reset-password")
  public ApiResponse<Object> resetPassword(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (!verifySvc.isResetEnabled()) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "密码找回功能未开启");
    String idf = body.get("identifier") == null ? "" : String.valueOf(body.get("identifier")).trim();
    String norm = idf.contains("@") ? idf.toLowerCase() : idf;
    String pw = body.get("newPassword") == null ? "" : String.valueOf(body.get("newPassword"));
    if (norm.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "请输入注册时使用的手机号或邮箱");
    if (pw.length() < 8) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "新密码长度至少 8 位");
    String ip = ClientLoginGuard.clientIp(req);
    long locked = loginGuard.lockedSeconds("c_reset", norm, ip);
    if (locked > 0) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "重置密码尝试过于频繁，请 " + Math.max(1, (locked + 59) / 60) + " 分钟后再试");
    String bidx = cipher.blindIndex(norm);
    List<Map<String,Object>> us = db.queryForList("SELECT id, status FROM c_user WHERE phone_bidx = ? OR email_bidx = ?", bidx, bidx);
    if (us.isEmpty()) { loginGuard.fail("c_reset", norm, ip); return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "验证码错误或已失效，请重新获取"); }
    try { verifySvc.verifyAndConsume("RESET_PWD", norm, body.get("code") == null ? null : String.valueOf(body.get("code"))); }
    catch (BizException be) { loginGuard.fail("c_reset", norm, ip); return ApiResponse.fail(be.code, be.getMessage()); }
    if (((Number) us.get(0).get("status")).intValue() != 1) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "该账号已被停用，请联系管理员");
    loginGuard.success("c_reset", norm);
    db.update("UPDATE c_user SET password_hash = ?, updated_at = now() WHERE id = ?", hasher.hash(pw), ((Number) us.get(0).get("id")).longValue());
    return ApiResponse.ok(Map.of("reset", true, "message", "密码已重置，请使用新密码登录")); }
}
