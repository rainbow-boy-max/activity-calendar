package com.ac.audit;
import com.ac.crypto.CipherProvider;
import java.nio.charset.StandardCharsets;
import java.util.List;
public class AuditChainService {
  private final CipherProvider crypto; private final LastHashProvider last;
  public AuditChainService(CipherProvider crypto, LastHashProvider last){ this.crypto=crypto; this.last=last; }
  public AuditRecord sign(AuditRecord r) {
    r.prevHash = last.lastRowHash(); r.keyVer = crypto.currentKeyVersion();
    String prev = r.prevHash == null ? "GENESIS" : r.prevHash;
    r.rowHash = crypto.digest((prev + "|" + r.canonical() + "|KV" + r.keyVer).getBytes(StandardCharsets.UTF_8));
    return r;
  }
  public boolean verify(List<AuditRecord> chain) {
    String prev = null;
    for (AuditRecord r : chain) {
      String expect = crypto.digest(((prev==null?"GENESIS":prev) + "|" + r.canonical() + "|KV" + r.keyVer).getBytes(StandardCharsets.UTF_8));
      if (!expect.equals(r.rowHash)) return false;
      if (prev != null && !prev.equals(r.prevHash)) return false;
      prev = r.rowHash;
    }
    return true;
  }
}
