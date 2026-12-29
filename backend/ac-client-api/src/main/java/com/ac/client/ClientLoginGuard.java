package com.ac.client;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** C 端登录/验证码登录防爆破：DB 持久化的失败窗口计数 + 临时锁定（账号级 5 次/15 分钟锁 15 分钟；IP 级 25 次/10 分钟锁 30 分钟） */
@Component
public class ClientLoginGuard {
  private final JdbcTemplate db;
  public ClientLoginGuard(JdbcTemplate db) { this.db = db; }

  private static String key(String kind, String scope, String value) {
    return "t:" + scope + ":" + kind + ":" + CAccountSupport.sha256Hex((value == null ? "" : value.trim().toLowerCase()));
  }
  private long remainSec(String k, long now) {
    List<Map<String,Object>> rows = null;
    try { rows = db.queryForList("SELECT locked_until FROM sec_login_throttle WHERE throttle_key = ?", k); } catch (Exception e) { return 0; }
    if (rows.isEmpty() || rows.get(0).get("locked_until") == null) return 0;
    Object o = rows.get(0).get("locked_until");
    long until = o instanceof Timestamp t ? t.getTime() : 0;
    return until > now ? (until - now + 999) / 1000 : 0;
  }
  public synchronized long lockedSeconds(String scope, String identifier, String ip) {
    long now = System.currentTimeMillis();
    long a = remainSec(key("u", scope, identifier), now);
    long b = remainSec(key("ip", scope, ip), now);
    return Math.max(a, b);
  }
  private synchronized void bump(String k, int threshold, int windowMin, int lockMin) {
    long now = System.currentTimeMillis();
    int count = 1; long windowStart = now; Timestamp locked = null;
    List<Map<String,Object>> rows = db.queryForList("SELECT fail_count, window_start, locked_until FROM sec_login_throttle WHERE throttle_key = ?", k);
    if (!rows.isEmpty()) {
      Map<String,Object> r = rows.get(0);
      Object ws = r.get("window_start"), lu = r.get("locked_until");
      long wsMs = ws instanceof Timestamp t ? t.getTime() : 0;
      int old = r.get("fail_count") == null ? 0 : ((Number) r.get("fail_count")).intValue();
      if (wsMs > now - windowMin * 60000L) { count = old + 1; windowStart = wsMs; } else { count = 1; windowStart = now; }
      if (lu instanceof Timestamp lt && lt.getTime() > now) locked = lt;
      else if (count >= threshold) { locked = new Timestamp(now + lockMin * 60000L); count = 0; }
    } else if (count >= threshold) { locked = new Timestamp(now + lockMin * 60000L); count = 0; }
    db.update("INSERT INTO sec_login_throttle(throttle_key, fail_count, window_start, locked_until, updated_at) VALUES (?,?,?,?,now()) " +
        "ON CONFLICT (throttle_key) DO UPDATE SET fail_count=EXCLUDED.fail_count, window_start=EXCLUDED.window_start, locked_until=EXCLUDED.locked_until, updated_at=now()",
        k, count, new Timestamp(windowStart), locked);
    if (Math.random() < 0.01) try { db.update("DELETE FROM sec_login_throttle WHERE updated_at < now() - interval '2 days'"); } catch (Exception ignored) {}
  }
  public void fail(String scope, String identifier, String ip) {
    bump(key("u", scope, identifier), 5, 15, 15);
    bump(key("ip", scope, ip), 25, 10, 30);
  }
  public void success(String scope, String identifier) {
    try { db.update("DELETE FROM sec_login_throttle WHERE throttle_key = ?", key("u", scope, identifier)); } catch (Exception ignored) {}
  }
  public static String clientIp(HttpServletRequest req) {
    String x = req.getHeader("X-Real-IP");
    return (x != null && !x.isBlank()) ? x.trim() : (req.getRemoteAddr() == null ? "" : req.getRemoteAddr());
  }
}
