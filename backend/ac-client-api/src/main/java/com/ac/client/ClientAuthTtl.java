package com.ac.client;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** C 端登录态有效期读取（短缓存 3 秒，后台调整后新登录立即使用新时长） */
@Component
public class ClientAuthTtl {
  private final JdbcTemplate db;
  private volatile long cacheUntil = 0;
  private volatile int cSec = 86400;
  public ClientAuthTtl(JdbcTemplate db) { this.db = db; }
  public int cTtlSeconds() {
    long now = System.currentTimeMillis();
    if (now >= cacheUntil) {
      try {
        List<Integer> r = db.queryForList("SELECT c_ttl_seconds FROM sys_auth_config WHERE id = 1", Integer.class);
        if (!r.isEmpty() && r.get(0) != null) cSec = r.get(0); }
      catch (Exception ignored) {}
      cacheUntil = now + 3000; }
    return cSec; }
}
