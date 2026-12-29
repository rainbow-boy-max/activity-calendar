package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 受控明文查看：@Requires("reg:reveal") + 登录口令二次验证 + 用途必填(≥8字) + 审计（审计不含明文值） */
@RestController
public class RevealController {
  private final JdbcTemplate db;
  private final CipherProvider crypto;
  private final UserStore users;
  private final AuditWriter audit;
  public RevealController(JdbcTemplate db, CipherProvider crypto, UserStore users, AuditWriter audit) {
    this.db = db; this.crypto = crypto; this.users = users; this.audit = audit; }
  @GetMapping("/api/b/registrations/{id}/reveal")
  @Requires("reg:reveal")
  @AllowPlain
  public ApiResponse<Object> reveal(@PathVariable long id,
      @RequestParam(defaultValue = "phone") String fieldKeys,
      @RequestParam String password,
      @RequestParam String reason,
      HttpServletRequest req) {
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long uid = Long.parseLong(p.userId());
    if (reason == null || reason.trim().length() < 8)
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "用途说明至少 8 个字（写入审计留痕）");
    if (!users.verifyPassword(uid, password))
      return ApiResponse.fail(ErrorCode.CODE_INVALID.code, "二次身份验证失败");
    List<Map<String,Object>> rs = db.queryForList("SELECT contact_phone_enc, contact_name_enc FROM reg_registration WHERE id = ?", id);
    if (rs.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "记录不存在");
    Map<String,Object> row = rs.get(0), out = new LinkedHashMap<>();
    for (String key : fieldKeys.split(",")) {
      String k = key.trim();
      if (k.equals("phone")) out.put("phone", dec(row.get("contact_phone_enc"), "reg.phone"));
      else if (k.equals("name")) out.put("name", dec(row.get("contact_name_enc"), "reg.name"));
    }
    audit.write(uid, p.role(), "reg:reveal", "reg", String.valueOf(id), 0, req.getRemoteAddr(), null, "{\"reason\":\"" + reason.replace("\"","'") + "\"}");
    return ApiResponse.ok(out); }
  private String dec(Object enc, String ctx) {
    return enc == null ? null : new String(crypto.open((String) enc, ctx), StandardCharsets.UTF_8); }
}
