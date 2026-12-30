package com.ac.admin;

import com.ac.domain.NoticeMailService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 活动开始自动通知：每 30 秒扫描一次；仅处理上次扫描之后新开始的活动（启动基线回溯 2 分钟），按用户去重，绝不对历史活动群发 */
@Component
public class ActivityStartNoticeScheduler implements ApplicationRunner {
  private final JdbcTemplate db;
  private final NoticeMailService mail;
  private final ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "activity-start-notice"); t.setDaemon(true); return t; });
  private volatile Instant lastScan = Instant.now();
  public ActivityStartNoticeScheduler(JdbcTemplate db, NoticeMailService mail) { this.db = db; this.mail = mail; }
  @Override public void run(ApplicationArguments args) { lastScan = Instant.now(); pool.scheduleWithFixedDelay(this::scanOnce, 5, 20, TimeUnit.SECONDS); }

  public void scanOnce() {
    try {
      Instant now = Instant.now(), from = lastScan;
      List<Map<String,Object>> acts = db.queryForList("SELECT id, code, title, start_at, location FROM act_activity WHERE deleted = 0 AND status = 'PUBLISHED' AND start_at > ? AND start_at <= ?", Timestamp.from(from), Timestamp.from(now));
      lastScan = now;
      for (Map<String,Object> a : acts) {
        long aid = ((Number) a.get("id")).longValue();
        String code = a.get("code") == null ? "" : String.valueOf(a.get("code"));
        String base = mail.getPublicBase();
        List<Map<String,Object>> regs = db.queryForList("SELECT DISTINCT ON (r.user_id) r.user_id, r.contact_name_enc FROM reg_registration r WHERE r.activity_id = ? AND r.deleted = 0 AND r.status NOT IN ('CANCELLED','REJECTED') AND r.user_id IS NOT NULL", aid);
        for (Map<String,Object> rg : regs) {
          try {
            long uid = ((Number) rg.get("user_id")).longValue();
            String email = mail.userEmail(uid); if (email == null || email.isBlank()) continue;
            Map<String,String> vars = mail.baseVars(base);
            vars.put("user_name", mail.userName(uid, mail.decryptContactName(rg.get("contact_name_enc"))));
            vars.put("activity_title", a.get("title") == null ? "活动" : String.valueOf(a.get("title")));
            vars.put("start_time", mail.fmtTime(a.get("start_at")));
            vars.put("location", a.get("location") == null ? "" : String.valueOf(a.get("location")));
            vars.put("activity_url", base + "/#activity=" + code);
            mail.sendMail("ACTIVITY_START", email, vars, "activity-start:" + aid, aid, true);
          } catch (Exception ignored) {}
        }
      }
    } catch (Exception ignored) {}
  }
}
