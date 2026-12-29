package com.ac.domain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class ActivityCycleTest {
  private static final long MIN = 60000L, H = 3600000L, DAY = 86400000L, T0 = 1767225600000L; // 2026-01-01 UTC

  @Test void singleActivityAllowsRegDuringRunningButNotAfterEnd() {
    Long start = T0 + 15 * DAY, end = T0 + 30 * DAY;
    // 报名 12.1 - 12.15（早于活动）合法；活动开始后 12.20 截止也合法；晚于活动结束非法
    assertNull(ActivityCycle.validateTiming(false, start, end, T0, T0 + 14 * DAY, null, null));
    assertNull(ActivityCycle.validateTiming(false, start, end, T0, T0 + 20 * DAY, null, null));
    assertNotNull(ActivityCycle.validateTiming(false, start, end, T0, T0 + 31 * DAY, null, null));
    assertNotNull(ActivityCycle.validateTiming(false, start, end, T0 + 10 * DAY, T0 + 5 * DAY, null, null));
    ActivityCycle.CycleInfo runningRegOpen = ActivityCycle.compute(false, start, end, T0, T0 + 20 * DAY, null, null, true, T0 + 16 * DAY);
    assertEquals("RUNNING", runningRegOpen.phase); assertTrue(runningRegOpen.regOpen); assertFalse(runningRegOpen.regClosed);
    ActivityCycle.CycleInfo beforeReg = ActivityCycle.compute(false, start, end, T0 + 2 * DAY, T0 + 14 * DAY, null, null, true, T0 + DAY);
    assertEquals("REG_NOT_STARTED", beforeReg.phase); assertTrue(beforeReg.regNotStarted); assertFalse(beforeReg.regOpen);
    ActivityCycle.CycleInfo regOpenPre = ActivityCycle.compute(false, start, end, T0, T0 + 14 * DAY, null, null, true, T0 + 5 * DAY);
    assertEquals("REG_OPEN", regOpenPre.phase); assertTrue(regOpenPre.regOpen);
    ActivityCycle.CycleInfo waitAct = ActivityCycle.compute(false, start, end, T0, T0 + 14 * DAY, null, null, true, T0 + 14 * DAY);
    assertEquals("REG_CLOSED_WAIT", waitAct.phase); assertFalse(waitAct.regOpen);
  }

  @Test void cycleMaxCountWithAndWithoutRest() {
    // 总区间 31 天（12.1 - 12.31 整天近似 31 天）
    long span = 31 * DAY;
    // D=7 天, R=0 -> L=7 天 -> N = floor((31-7)/7)+1 = 4
    assertEquals(4, ActivityCycle.maxCycles(T0, T0 + span, 7 * DAY, 7 * DAY));
    // D=5 天, R=2 天 -> L=7 天 -> N = 4；第4期结束于 T0+26d，剩 5 天
    assertEquals(4, ActivityCycle.maxCycles(T0, T0 + span, 5 * DAY, 7 * DAY));
    assertNotNull(ActivityCycle.validateTiming(true, T0, T0 + 2 * DAY, null, null, 7 * 1440, 0)); // 连1场都排不下
  }

  @Test void cycleSessionsAndRestPhaseComputedAccurately() {
    // 每场 5 天休 2 天，共 4 场：第 1 场 [0,5d)，休息 [5d,7d)，第 2 场 [7d,12d)
    Long until = null; Integer D = 5 * 1440, R = 2 * 1440;
    ActivityCycle.CycleInfo s1 = ActivityCycle.compute(true, T0, T0 + 31 * DAY, null, null, D, R, true, T0 + 3 * DAY);
    assertEquals("RUNNING", s1.phase); assertEquals(0, s1.index); assertEquals(4, s1.totalCycles); assertEquals(T0 + 5 * DAY, s1.curEndMs);
    ActivityCycle.CycleInfo rest = ActivityCycle.compute(true, T0, T0 + 31 * DAY, null, null, D, R, true, T0 + 5 * DAY + 1);
    assertEquals("RESTING", rest.phase); assertEquals(1, rest.index); assertEquals(T0 + 7 * DAY, rest.curStartMs); assertFalse(rest.ended);
    ActivityCycle.CycleInfo s2 = ActivityCycle.compute(true, T0, T0 + 31 * DAY, null, null, D, R, true, T0 + 8 * DAY);
    assertEquals(1, s2.index); assertTrue(s2.inSession); assertEquals(T0 + 12 * DAY, s2.curEndMs);
    // 第 4 期 [21d, 26d)，第 26d 之后虽然整场区间到 31d 但完整周期已排完 -> 已结束
    ActivityCycle.CycleInfo afterN = ActivityCycle.compute(true, T0, T0 + 31 * DAY, null, null, D, R, true, T0 + 27 * DAY);
    assertTrue(afterN.ended);
    // 整场总区间 start_at/end_at 不被当前期覆盖
    assertEquals(T0, afterN.totalStartMs); assertEquals(T0 + 31 * DAY, afterN.totalEndMs);
    ActivityCycle.CycleInfo noAuto = ActivityCycle.compute(true, T0, T0 + 31 * DAY, null, null, D, R, false, T0 + 6 * DAY);
    assertEquals(1, noAuto.totalCycles); assertTrue(noAuto.ended);
  }

  @Test void perCycleIndependentRegistrationTargetsNextUnstartedSession() {
    Integer D = 5 * 1440, R = 2 * 1440; // L=7d, N=4, sessions start 0,7,14,21d
    // day 2 (session 0 running): unified reg still open until regEnd, perCycle targets session 1 at day 7
    Long globalEnd = null;
    ActivityCycle.CycleInfo uni = ActivityCycle.compute(true, T0, T0 + 31 * DAY, T0 - DAY, globalEnd, D, R, true, false, T0 + 2 * DAY);
    assertTrue(uni.regOpen); assertEquals("0", uni.key);
    ActivityCycle.CycleInfo pc = ActivityCycle.compute(true, T0, T0 + 31 * DAY, T0 - DAY, globalEnd, D, R, true, true, T0 + 2 * DAY);
    assertTrue(pc.regOpen); assertEquals("1", pc.key); assertEquals(T0 + 7 * DAY, pc.regTargetStartMs); assertEquals(T0 + 7 * DAY, pc.regEndMs);
    // day 6.5 (rest between 0 and 1): still targets session 1 closing at day 7
    ActivityCycle.CycleInfo pcRest = ActivityCycle.compute(true, T0, T0 + 31 * DAY, T0 - DAY, globalEnd, D, R, true, true, T0 + 6 * DAY + H);
    assertEquals("1", pcRest.key); assertEquals(T0 + 7 * DAY, pcRest.regEndMs); assertTrue(pcRest.regOpen);
    // right at day 7 session 1 starts: cutoff reached -> targets session 2 at day 14 (session 1 auto-cutoff)
    ActivityCycle.CycleInfo pcCut = ActivityCycle.compute(true, T0, T0 + 31 * DAY, T0 - DAY, globalEnd, D, R, true, true, T0 + 7 * DAY);
    assertEquals("2", pcCut.key); assertEquals(T0 + 14 * DAY, pcCut.regEndMs);
    // after last session (index 3, start day 21) has started on day 22: no more sessions, regClosed=true but NOT ended while last session still running
    ActivityCycle.CycleInfo pcLast = ActivityCycle.compute(true, T0, T0 + 31 * DAY, T0 - DAY, globalEnd, D, R, true, true, T0 + 22 * DAY);
    assertFalse(pcLast.ended); assertTrue(pcLast.regClosed); assertFalse(pcLast.regOpen);
  }
}
