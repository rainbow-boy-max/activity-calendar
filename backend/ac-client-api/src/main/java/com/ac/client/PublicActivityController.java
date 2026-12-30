package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.ActivityCycle;
import java.sql.Timestamp;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/activities")
public class PublicActivityController {
  private final JdbcTemplate db;
  public PublicActivityController(JdbcTemplate db) { this.db = db; }
  private static final String SEL =
      "SELECT code, title, summary, cover_url AS cover, location, category, category_id, scope_type, voucher_enabled, voucher_window, voucher_need_approved, reward_enabled, reward_type, reward_name, recur_enabled, recur_interval, recur_unit, auto_next, session_minutes, rest_minutes, cycle_reg_mode, limit_enabled, limit_max, limit_scope, content_html AS content, " +
      "(SELECT COALESCE(string_agg(s.name, '、' ORDER BY s.sort, s.id), '') FROM act_site_bind b JOIN site_def s ON s.id = b.site_id WHERE b.activity_id = act_activity.id) AS site_names, " +
      "(SELECT COALESCE(json_agg(b.site_id)::text, '[]') FROM act_site_bind b WHERE b.activity_id = act_activity.id) AS site_ids_json, " +
      "(SELECT count(*) FROM act_doc_bind db2 WHERE db2.activity_id = act_activity.id) AS member_doc_count,  quota_total, quota_used, " +
      "quota_total - quota_used AS quota_left, start_at, end_at, reg_start_at, reg_end_at FROM act_activity ";
  @GetMapping("")
  public ApiResponse<Object> list(@RequestParam(defaultValue = "30") int size) {
    int n = Math.min(Math.max(size, 1), 50);
    List<Map<String,Object>> rs = db.queryForList(SEL + "WHERE status = 'PUBLISHED' AND deleted = 0 ORDER BY pinned DESC, created_at DESC LIMIT ?", n);
    return ApiResponse.ok(rs.stream().map(PublicActivityController::shape).toList()); }
  @GetMapping("/{code}")
  public ApiResponse<Object> detail(@PathVariable String code) {
    List<Map<String,Object>> rs = db.queryForList(SEL + "WHERE code = ? AND status = 'PUBLISHED' AND deleted = 0", code);
    return rs.isEmpty() ? ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在或未发布") : ApiResponse.ok(shape(rs.get(0))); }

  @GetMapping("/{code}/countdown")
  public ApiResponse<Object> countdown(@PathVariable String code) {
    List<Map<String,Object>> rs = db.queryForList("SELECT start_at, end_at, reg_start_at, reg_end_at, recur_enabled, session_minutes, rest_minutes, cycle_reg_mode, auto_next FROM act_activity WHERE code = ? AND status = 'PUBLISHED' AND deleted = 0", code);
    if (rs.isEmpty()) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在或未发布");
    long now = System.currentTimeMillis();
    CycleInfoPack pack = packOf(rs.get(0), now);
    ActivityCycle.CycleInfo ci = pack.ci;
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("phase", ci.phase); m.put("label", pack.label); m.put("targetKind", pack.targetKind); m.put("targetAt", pack.targetAt);
    m.put("curStartAt", ci.curStartMs); m.put("curEndAt", ci.curEndMs); m.put("nextStartAt", ci.nextStartMs > 0 ? ci.nextStartMs : null);
    m.put("totalStartAt", ci.totalStartMs); m.put("totalEndAt", ci.totalEndMs);
    m.put("regStartAt", ci.hasRegStart ? ci.regStartMs : null); m.put("regEndAt", ci.regEndMs); m.put("regEffectiveEndAt", ci.regEndMs);
    m.put("regTargetStartAt", ci.regTargetStartMs); m.put("perCycleReg", ci.perCycleReg); m.put("regTargetSessionNo", ci.regTargetIndex + 1);
    m.put("regClosed", ci.regClosed); m.put("regNotStarted", ci.regNotStarted); m.put("regOpen", ci.regOpen);
    m.put("inSession", ci.inSession); m.put("resting", ci.resting); m.put("ended", ci.ended);
    m.put("cycleIndex", ci.index); m.put("cycleNo", ci.index + 1); m.put("totalCycles", ci.totalCycles); m.put("serverNow", now);
    return ApiResponse.ok(m); }

  private static final class CycleInfoPack {
    ActivityCycle.CycleInfo ci; String label, targetKind; long targetAt;
  }
  private static CycleInfoPack packOf(Map<String,Object> r, long now) {
    CycleInfoPack p = new CycleInfoPack();
    ActivityCycle.CycleInfo ci = cycleOf(r, now); p.ci = ci;
    boolean recur = num(r.get("recur_enabled")) == 1;
    switch (ci.phase) {
      case "ENDED" -> { p.targetKind = "NONE"; p.targetAt = ci.totalEndMs; p.label = "已结束"; }
      case "RUNNING" -> { p.targetKind = "ACT_END"; p.targetAt = ci.curEndMs; p.label = ci.perCycleReg && ci.regOpen ? ("本场进行中 · 可报第 " + (ci.regTargetIndex + 1) + " 期") : (recur ? (ci.regOpen ? "本场进行中 · 可报名" : "本场进行中") : (ci.regOpen ? "活动进行中 · 可报名" : "活动进行中")); }
      case "RESTING" -> { p.targetKind = "NEXT_START"; p.targetAt = ci.curStartMs; p.label = ci.perCycleReg && ci.regOpen ? ("场间休息 · 可报第 " + (ci.regTargetIndex + 1) + " 期") : (ci.regOpen ? "场间休息 · 可报名" : "场间休息"); }
      case "REG_NOT_STARTED" -> { p.targetKind = "REG_START"; p.targetAt = ci.regStartMs; p.label = "距报名开始"; }
      case "REG_OPEN" -> { p.targetKind = "REG_END"; p.targetAt = ci.regEndMs; p.label = ci.perCycleReg ? ("第 " + (ci.regTargetIndex + 1) + " 期报名截止") : "距报名截止"; }
      default -> { p.targetKind = "ACT_START"; p.targetAt = ci.curStartMs; p.label = "距活动开始"; }
    }
    return p;
  }

  private static Map<String,Object> shape(Map<String,Object> r) {
    Map<String,Object> m = new LinkedHashMap<>(r);
    m.put("start_at", toMs(r.get("start_at"))); m.put("end_at", toMs(r.get("end_at")));
    m.put("reg_start_at", r.get("reg_start_at") == null ? null : toMs(r.get("reg_start_at")));
    m.put("reg_end_at", r.get("reg_end_at") == null ? null : toMs(r.get("reg_end_at")));
    long now = System.currentTimeMillis();
    ActivityCycle.CycleInfo ci = cycleOf(r, now);
    boolean recur = num(r.get("recur_enabled")) == 1;
    m.put("regClosed", ci.regClosed); m.put("regNotStarted", ci.regNotStarted); m.put("regOpen", ci.regOpen); m.put("phase", ci.phase);
    m.put("cur_reg_cutoff", ci.regEndMs); m.put("per_cycle_reg", ci.perCycleReg ? 1 : 0); m.put("reg_target_start", ci.regTargetStartMs);
    m.put("cur_session_start", ci.curStartMs); m.put("cur_session_end", ci.curEndMs);
    m.put("next_session_start", ci.nextStartMs > 0 ? ci.nextStartMs : null);
    m.put("total_cycles", ci.totalCycles); m.put("cycle_no", ci.index + 1);
    m.put("recurEnabled", recur ? 1 : 0); m.put("cycleIndex", ci.index);
    if (recur) {
      long dm = r.get("session_minutes") != null ? num(r.get("session_minutes")) : Math.max(1L, (ci.totalEndMs - ci.totalStartMs) / 60000L);
      long rm = num(r.get("rest_minutes"));
      m.put("periodLabel", "单场持续 " + ActivityCycle.durationLabel(dm) + (rm > 0 ? " · 场间休 " + ActivityCycle.durationLabel(rm) : " · 连续不休息"));
    } else m.put("periodLabel", "");
    m.put("limitEnabled", num(r.get("limit_enabled")));
    m.put("limitMax", num(r.get("limit_max")));
    m.put("limitScope", r.get("limit_scope"));
    return m; }
  private static long num(Object o) { return o instanceof Number n ? n.longValue() : 0L; }
  static ActivityCycle.CycleInfo cycleOf(Map<String,Object> r, long now) {
    long s0 = toMs(r.get("start_at")), e0 = toMs(r.get("end_at"));
    Long rs = r.get("reg_start_at") == null ? null : Long.valueOf(toMs(r.get("reg_start_at")));
    Long re = r.get("reg_end_at") == null ? null : Long.valueOf(toMs(r.get("reg_end_at")));
    Integer sm = r.get("session_minutes") == null ? null : Integer.valueOf((int) num(r.get("session_minutes")));
    Integer rm = r.get("rest_minutes") == null ? 0 : Integer.valueOf((int) num(r.get("rest_minutes")));
    return ActivityCycle.compute(num(r.get("recur_enabled")) == 1, s0, e0, rs, re, sm, rm, num(r.getOrDefault("auto_next", 1)) == 1, "PER_CYCLE".equals(r.get("cycle_reg_mode")), now); }
  private static long toMs(Object v) { return v instanceof Timestamp t ? t.getTime() : v instanceof Number n ? n.longValue() : 0; }
}
