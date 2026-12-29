package com.ac.client;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** SSE 实时活动流：每 2s 检查已发布活动签名（数量+最大更新时间），变更即广播。降级由客户端 30s 轮询兜底。 */
@Component
public class SseHub {
  private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
  private final ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "sse-hub"); t.setDaemon(true); return t; });
  private final JdbcTemplate db;
  private volatile String lastSig = "";
  public SseHub(JdbcTemplate db) {
    this.db = db;
    pool.scheduleWithFixedDelay(this::tick, 3, 2, TimeUnit.SECONDS); }
  public SseEmitter subscribe() {
    SseEmitter em = new SseEmitter(0L);
    emitters.add(em);
    em.onCompletion(() -> emitters.remove(em)); em.onTimeout(() -> emitters.remove(em)); em.onError((e) -> emitters.remove(em));
    try { em.send(SseEmitter.event().name("activity").data("connected")); } catch (Exception ignored) {}
    return em; }
  private void tick() {
    try {
      String sig = db.queryForObject("SELECT (count(*) || ':' || COALESCE(EXTRACT(EPOCH FROM MAX(updated_at))::bigint, 0)) FROM act_activity WHERE status = 'PUBLISHED' AND deleted = 0", String.class);
      if (lastSig.isEmpty()) { lastSig = sig; return; }
      if (!sig.equals(lastSig)) { lastSig = sig; broadcast("changed"); }
      else heartbeat();
    } catch (Exception ignored) {} }
  private void heartbeat() { broadcastHeartbeat(); }
  private void broadcast(String payload) {
    for (SseEmitter em : emitters) { try { em.send(SseEmitter.event().name("activity").data(payload)); } catch (Exception ex) { emitters.remove(em); } } }
  private void broadcastHeartbeat() {
    for (SseEmitter em : emitters) { try { em.send(SseEmitter.event().comment("ping")); } catch (Exception ex) { emitters.remove(em); } } }
  @PreDestroy void shutdown() { pool.shutdownNow(); }
}