package com.ac.admin;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** 登录态有效期配置读取（短缓存 3 秒，改后新签发令牌立即生效） */
@Service
public class AuthTtlService {
  public static final int MIN_SECONDS = 300;         // 5 分钟
  public static final int MAX_SECONDS = 2592000;     // 30 天
  private final JdbcTemplate db;
  private volatile long cacheUntil = 0;
  private volatile int cSec = 86400, bSec = 21600;
  public AuthTtlService(JdbcTemplate db) { this.db = db; }

  private void refreshIfNeeded() {
    long now = System.currentTimeMillis();
    if (now < cacheUntil) return;
    try {
      List<Map<String,Object>> r = db.queryForList("SELECT c_ttl_seconds, b_ttl_seconds FROM sys_auth_config WHERE id = 1");
      if (!r.isEmpty()) {
        cSec = ((Number) r.get(0).get("c_ttl_seconds")).intValue();
        bSec = ((Number) r.get(0).get("b_ttl_seconds")).intValue(); }
    } catch (Exception ignored) {}
    cacheUntil = now + 3000; }

  public int bTtl() { refreshIfNeeded(); return bSec; }
  public int cTtl() { refreshIfNeeded(); return cSec; }

  public String update(Integer cNew, Integer bNew) {
    if (cNew == null && bNew == null) return "没有需要修改的字段";
    if (cNew != null && (cNew < MIN_SECONDS || cNew > MAX_SECONDS)) return "用户端有效期需在 300 秒（5 分钟）至 2592000 秒（30 天）之间";
    if (bNew != null && (bNew < MIN_SECONDS || bNew > MAX_SECONDS)) return "管理端有效期需在 300 秒（5 分钟）至 2592000 秒（30 天）之间";
    db.update("UPDATE sys_auth_config SET c_ttl_seconds = COALESCE(?, c_ttl_seconds), b_ttl_seconds = COALESCE(?, b_ttl_seconds), updated_at = now() WHERE id = 1", cNew, bNew);
    cacheUntil = 0; refreshIfNeeded();
    return null; }

  public Map<String,Object> info() {
    refreshIfNeeded();
    return Map.of("cTtlSeconds", cSec, "bTtlSeconds", bSec, "minSeconds", MIN_SECONDS, "maxSeconds", MAX_SECONDS); }
}
