package com.ac.domain;

/** 统一时间模型与周期推算（纯函数，后台与 C 端共用）。
 *  startAt/endAt 永远代表整场活动总区间（非周期时即单场起止，周期时为整场延续区间，首期开始=totalStartMs）。
 *  报名时间独立：regStartAt（可空=不限开始）~ regEndAt（可空=默认开放至整场结束 totalEndMs），允许活动进行中继续报名。
 *  周期参数：单场持续 D=sessionMinutes 分钟、场间休息 R=restMinutes 分钟，步长 L=D+R；
 *  完整周期数 N = max(0, floor((totalEnd - totalStart - D)/L) + 1)，残期不足一场不排。 */
public final class ActivityCycle {
  private ActivityCycle() {}
  public static final long MIN_MS = 60000L, HOUR_MS = 3600000L, DAY_MS = 86400000L;

  public static class CycleInfo {
    public long totalStartMs, totalEndMs, curStartMs, curEndMs, nextStartMs;
    public long regStartMs, regEndMs; // regEndMs 为生效截止（未填时回退 totalEndMs）
    public boolean hasRegStart, hasRegEnd;
    public long index; // 当前进行或最近即将开始的 0 基期号
    public int totalCycles;
    public boolean inSession, resting, ended, upcoming, regClosed, regNotStarted, regOpen;
    public String phase; // ENDED / RUNNING / RESTING / REG_CLOSED_WAIT / REG_OPEN / REG_NOT_STARTED
    public String key; // 报名 cycle_key（每期独立模式=报名目标场次期号）
    public boolean perCycleReg; public long regTargetStartMs, regTargetIndex;
  }

  public static int maxCycles(long totalStartMs, long totalEndMs, long durMs, long stepMs) {
    if (stepMs <= 0 || durMs <= 0) return 0;
    long rem = totalEndMs - totalStartMs - durMs;
    if (rem < 0) return 0;
    return (int) Math.min(Integer.MAX_VALUE, (rem / stepMs) + 1);
  }

  public static String validateTiming(boolean recur, Long totalStartMs, Long totalEndMs,
                                      Long regStartMs, Long regEndMs, Integer sessionMinutes, Integer restMinutes) {
    if (totalStartMs == null || totalEndMs == null) return "活动开始时间和结束时间必填";
    if (totalEndMs <= totalStartMs) return "活动结束时间必须晚于活动开始时间";
    if (regStartMs != null && regEndMs != null && regEndMs < regStartMs) return "报名截止时间不能早于报名开始时间";
    if (regEndMs != null && regEndMs > totalEndMs) return "报名截止时间不能晚于活动结束时间";
    if (recur) {
      if (sessionMinutes == null || sessionMinutes < 1 || sessionMinutes > 525600) return "请设置单场持续时长（1 分钟 ~ 365 天）";
      int r = restMinutes == null ? 0 : restMinutes;
      if (r < 0 || r > 525600) return "场间休息时长需为 0 ~ 365 天";
      long D = sessionMinutes * MIN_MS, L = (sessionMinutes + (long) r) * MIN_MS;
      if (maxCycles(totalStartMs, totalEndMs, D, L) < 1) return "当前整场时间区间内连 1 个完整单场都排不下，请延长整场结束时间或缩短单场持续时长";
    }
    return null;
  }

  public static String durationLabel(long minutes) {
    if (minutes % 1440 == 0) return (minutes / 1440) + " 天";
    if (minutes % 60 == 0) return (minutes / 60) + " 小时";
    return minutes + " 分钟";
  }

  public static CycleInfo compute(boolean recur, long totalStartMs, long totalEndMs, Long regStartMs, Long regEndMs,
                                  Integer sessionMinutes, Integer restMinutes, boolean autoNext, long nowMs) {
    return compute(recur, totalStartMs, totalEndMs, regStartMs, regEndMs, sessionMinutes, restMinutes, autoNext, false, nowMs);
  }

  public static CycleInfo compute(boolean recur, long totalStartMs, long totalEndMs, Long regStartMs, Long regEndMs,
                                  Integer sessionMinutes, Integer restMinutes, boolean autoNext, boolean perCycleReg, long nowMs) {
    CycleInfo c = new CycleInfo();
    c.perCycleReg = recur && perCycleReg;
    c.totalStartMs = totalStartMs; c.totalEndMs = totalEndMs;
    c.hasRegStart = regStartMs != null; c.regStartMs = regStartMs != null ? regStartMs : Long.MIN_VALUE / 4;
    c.hasRegEnd = regEndMs != null; c.regEndMs = regEndMs != null ? regEndMs : totalEndMs;
    long D = (sessionMinutes != null && sessionMinutes > 0 ? sessionMinutes.longValue() : Math.max(1L, (totalEndMs - totalStartMs) / MIN_MS)) * MIN_MS;
    long R = (restMinutes != null && restMinutes > 0 ? restMinutes.longValue() : 0L) * MIN_MS;
    long L = D + R;

    if (!recur) {
      c.totalCycles = 1; c.index = 0; c.curStartMs = totalStartMs; c.curEndMs = totalEndMs; c.nextStartMs = 0;
      c.inSession = nowMs >= totalStartMs && nowMs < totalEndMs;
      c.ended = nowMs >= totalEndMs;
    } else {
      int n = maxCycles(totalStartMs, totalEndMs, D, L);
      if (!autoNext && n > 1) n = 1;
      c.totalCycles = n;
      if (n == 0 || nowMs >= totalEndMs) {
        c.ended = true; c.index = Math.max(0, n - 1);
        c.curStartMs = totalStartMs + c.index * L; c.curEndMs = Math.min(totalEndMs, c.curStartMs + D);
      } else if (nowMs < totalStartMs) {
        c.index = 0; c.curStartMs = totalStartMs; c.curEndMs = totalStartMs + D;
        c.upcoming = true;
      } else {
        long k = (nowMs - totalStartMs) / L;
        if (k >= n) {
          c.ended = true; c.index = n - 1;
          c.curStartMs = totalStartMs + c.index * L; c.curEndMs = c.curStartMs + D;
        } else {
          long sk = totalStartMs + k * L, ek = sk + D;
          if (nowMs < ek) {
            c.index = k; c.curStartMs = sk; c.curEndMs = ek; c.inSession = true;
            c.nextStartMs = (k + 1 < n) ? sk + L : 0;
          } else if (k + 1 < n) {
            c.index = k + 1; c.curStartMs = totalStartMs + (k + 1) * L; c.curEndMs = c.curStartMs + D;
            c.resting = true; c.upcoming = true;
            c.nextStartMs = c.curStartMs;
          } else {
            c.ended = true; c.index = k; c.curStartMs = sk; c.curEndMs = ek;
          }
        }
      }
    }
    if (c.perCycleReg) {
      // 每期独立截止：目标场次 = 尚未开场的最早一期（当前场次进行中或休息期时自动顺延到下一未开场期）
      int n = c.totalCycles;
      long rk = -1;
      if (!c.ended && n > 0) {
        for (long j = 0; j < n; j++) {
          long sj = totalStartMs + j * L;
          if (sj > nowMs) { rk = j; break; }
        }
      }
      if (rk >= 0) {
        c.regTargetIndex = rk; c.regTargetStartMs = totalStartMs + rk * L;
        c.regEndMs = c.hasRegEnd ? Math.min(regEndMs, c.regTargetStartMs) : c.regTargetStartMs;
        c.key = String.valueOf(rk);
      } else {
        c.regTargetIndex = n; c.regTargetStartMs = totalStartMs + (long) n * L;
        c.regEndMs = c.hasRegEnd ? Math.min(regEndMs, nowMs) : nowMs;
        c.key = String.valueOf(Math.max(0, n - 1));
      }
      c.regNotStarted = !c.ended && c.hasRegStart && nowMs < c.regStartMs;
      c.regClosed = c.ended || rk < 0 || nowMs >= c.regEndMs;
      c.regOpen = !c.regClosed && !c.regNotStarted;
      if (c.ended) c.phase = "ENDED";
      else if (c.inSession) c.phase = "RUNNING";
      else if (c.resting) c.phase = "RESTING";
      else if (c.regNotStarted) c.phase = "REG_NOT_STARTED";
      else if (c.regOpen) c.phase = "REG_OPEN";
      else c.phase = "REG_CLOSED_WAIT";
      return c;
    }
    c.key = String.valueOf(c.index);
    c.regTargetStartMs = c.curStartMs;
    c.regTargetIndex = c.index;
    c.regNotStarted = !c.ended && c.hasRegStart && nowMs < c.regStartMs;
    c.regClosed = c.ended || nowMs >= c.regEndMs;
    c.regOpen = !c.ended && !c.regNotStarted && !c.regClosed;
    if (c.ended) c.phase = "ENDED";
    else if (c.inSession) c.phase = "RUNNING";
    else if (c.resting) c.phase = "RESTING";
    else if (c.regNotStarted) c.phase = "REG_NOT_STARTED";
    else if (!c.regClosed) c.phase = "REG_OPEN";
    else c.phase = "REG_CLOSED_WAIT";
    return c;
  }
}
