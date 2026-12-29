package com.ac.security;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 登录失败锁定：5 次失败锁 15 分钟（等保三级：登录失败处理） */
public class LockoutService {
  private static final int MAX_FAILS = 5;
  private static final long LOCK_MS = 15 * 60 * 1000L;
  private record State(int fails, long lockedUntil) {}
  private final Map<String, State> store = new ConcurrentHashMap<>();
  public boolean isLocked(String key) {
    State s = store.get(key);
    return s != null && System.currentTimeMillis() < s.lockedUntil(); }
  public long lockedForSeconds(String key) {
    State s = store.get(key);
    if (s == null) return 0;
    long d = s.lockedUntil() - System.currentTimeMillis();
    return d > 0 ? d / 1000 + 1 : 0; }
  public void recordFail(String key) {
    State s = store.get(key);
    boolean expired = s != null && s.lockedUntil() > 0 && System.currentTimeMillis() >= s.lockedUntil();
    int fails = (s == null || expired) ? 1 : s.fails() + 1;
    long until = fails >= MAX_FAILS ? System.currentTimeMillis() + LOCK_MS : 0;
    store.put(key, new State(fails, until)); }
  public void reset(String key) { store.remove(key); }
}
