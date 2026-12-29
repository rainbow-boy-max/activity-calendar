package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.crypto.CipherProvider;
import com.ac.security.JwtService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

/** 登录账号绑定的「我的报名」：列表、修改、取消（无需取回码） */
@RestController
@RequestMapping("/api/c/account")
public class MyRegistrationsController {
  private final RegistrationStore store;
  private final JdbcTemplate db;
  private final JwtService jwt;
  public MyRegistrationsController(RegistrationStore store, JdbcTemplate db, JwtService jwt) { this.store = store; this.db = db; this.jwt = jwt; }

  private long uid(String auth) {
    Long u = CAccountSupport.resolveUserId(jwt, db, auth);
    if (u == null) throw new BizException(2001, "请先登录账号");
    return u; }

  @GetMapping("/registrations")
  public ApiResponse<Object> list(@RequestHeader(value="Authorization", required=false) String auth) {
    return ApiResponse.ok(store.listMine(uid(auth))); }

  @PutMapping("/registrations/{id}")
  public ApiResponse<Object> update(@PathVariable long id, @RequestHeader(value="Authorization", required=false) String auth, @RequestBody Map<String,Object> body) {
    @SuppressWarnings("unchecked") Map<String,Object> answers = (Map<String,Object>) body.get("answers");
    return ApiResponse.ok(store.updateMine(uid(auth), id, answers == null ? Map.of() : answers)); }

  @PostMapping("/registrations/{id}/cancel")
  public ApiResponse<Object> cancel(@PathVariable long id, @RequestHeader(value="Authorization", required=false) String auth) {
    return ApiResponse.ok(store.cancelMine(uid(auth), id)); }
}
