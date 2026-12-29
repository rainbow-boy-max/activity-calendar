package com.ac.audit;
import com.ac.crypto.BcSmCipherProvider;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
public class AuditChainTest {
  private BcSmCipherProvider p() { return BcSmCipherProvider.fromBase64(Base64.getEncoder().encodeToString(new byte[32])); }
  private AuditRecord rec(String actor, String action) {
    AuditRecord r = new AuditRecord();
    r.ts = System.nanoTime(); r.actor = actor; r.actorRole = "SYS_ADMIN"; r.action = action;
    r.targetType = "activity"; r.targetId = "1"; r.result = 0; r.ip = "127.0.0.1"; r.traceId = "t1";
    return r;
  }
  // 模拟数据库里"取最后一行 row_hash"的真实行为：链是状态化的
  private static class FakeStore implements LastHashProvider {
    String last;
    @Override public String lastRowHash() { return last; }
  }
  @Test void chainVerifies() {
    FakeStore store = new FakeStore();
    AuditChainService svc = new AuditChainService(p(), store);
    List<AuditRecord> chain = new ArrayList<>();
    for (String[] row : new String[][] { {"alice","login"}, {"bob","publish"}, {"alice","export-plain"} }) {
      AuditRecord r = svc.sign(rec(row[0], row[1]));
      store.last = r.rowHash;
      chain.add(r);
    }
    assertEquals(3, chain.size());
    assertNotNull(chain.get(2).prevHash, "第三条必须串到第二条的 row_hash");
    assertTrue(svc.verify(chain), "未篡改的链应当校验通过");
  }
  @Test void tamperDetected() {
    FakeStore store = new FakeStore();
    AuditChainService svc = new AuditChainService(p(), store);
    List<AuditRecord> chain = new ArrayList<>();
    for (String[] row : new String[][] { {"alice","login"}, {"bob","publish"} }) {
      AuditRecord r = svc.sign(rec(row[0], row[1])); store.last = r.rowHash; chain.add(r);
    }
    chain.get(0).action = "delete-everything";
    assertFalse(svc.verify(chain), "改掉历史行的 action 必须被检出（等保三级审计防篡改）");
  }
  @Test void rowInsertionDetected() {
    FakeStore store = new FakeStore();
    AuditChainService svc = new AuditChainService(p(), store);
    List<AuditRecord> chain = new ArrayList<>();
    for (String[] row : new String[][] { {"a","x"}, {"b","y"}, {"c","z"} }) {
      AuditRecord r = svc.sign(rec(row[0], row[1])); store.last = r.rowHash; chain.add(r);
    }
    chain.remove(1); // 中间删除一行
    assertFalse(svc.verify(chain), "抽掉中间一行必须导致断链");
  }
}
