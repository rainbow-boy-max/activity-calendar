package com.ac.admin;
import com.ac.security.TokenRegistry;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** 基于 PostgreSQL 的 TokenRegistry：重启/部署容器不丢版本号与注销名单；改密、登出仍即时吊销 */
public class DbTokenRegistry implements TokenRegistry {
  private final JdbcTemplate db;
  public DbTokenRegistry(JdbcTemplate db) { this.db = db; }

  @Override public long tokenVersion(String userId) {
    if (userId == null) return 1L;
    try {
      List<Long> r = db.queryForList("SELECT token_version FROM sys_token_state WHERE user_key = ?", Long.class, userId);
      return r.isEmpty() || r.get(0) == null ? 1L : r.get(0);
    } catch (Exception e) { return 1L; }
  }

  @Override public void bumpVersion(String userId) {
    if (userId == null) return;
    db.update("INSERT INTO sys_token_state(user_key, token_version, updated_at) VALUES (?, 2, now()) " +
      "ON CONFLICT (user_key) DO UPDATE SET token_version = sys_token_state.token_version + 1, updated_at = now()", userId);
  }

  @Override public void revoke(String jti) {
    if (jti == null || jti.isBlank()) return;
    db.update("INSERT INTO sys_revoked_jti(jti, exp_at) VALUES (?, now() + interval '32 days') ON CONFLICT (jti) DO NOTHING", jti);
    try { db.update("DELETE FROM sys_revoked_jti WHERE exp_at < now()"); } catch (Exception ignored) {}
  }

  @Override public boolean revoked(String jti) {
    if (jti == null || jti.isBlank()) return false;
    try {
      Long c = db.queryForObject("SELECT count(*) FROM sys_revoked_jti WHERE jti = ?", Long.class, jti);
      return c != null && c > 0;
    } catch (Exception e) { return false; }
  }
}
