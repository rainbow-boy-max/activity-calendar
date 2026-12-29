package com.ac.admin;
import com.ac.audit.AuditChainService;
import com.ac.audit.AuditRecord;
import com.ac.audit.LastHashProvider;
import com.ac.crypto.CipherProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.util.List;

/** 审计落真实 DB（sec_audit_log，append-only 触发器保护），行哈希串链 */
@Component
public class AuditWriter implements LastHashProvider {
  private final JdbcTemplate db;
  private final AuditChainService chain;
  public AuditWriter(JdbcTemplate db, CipherProvider crypto) {
    this.db = db; this.chain = new AuditChainService(crypto, this); }
  public void write(long actorId, String actorRole, String action, String targetType,
                    String targetId, int result, String ip, String traceId, String detailJson) {
    AuditRecord r = new AuditRecord();
    r.ts = System.currentTimeMillis(); r.actor = String.valueOf(actorId); r.actorRole = actorRole;
    r.action = action; r.targetType = targetType; r.targetId = targetId; r.result = result;
    r.ip = ip; r.traceId = traceId; r.detail = detailJson;
    chain.sign(r);
    db.update("INSERT INTO sec_audit_log(actor_id, actor_role, action, target_type, target_id, result, ip, trace_id, detail, prev_hash, row_hash, key_ver) VALUES (?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
        actorId, actorRole, action, targetType, targetId, result, ip, traceId, detailJson, r.prevHash, r.rowHash, r.keyVer); }
  @Override public String lastRowHash() {
    List<String> rs = db.queryForList("SELECT row_hash FROM sec_audit_log ORDER BY id DESC, ts DESC LIMIT 1", String.class);
    return rs.isEmpty() ? null : rs.get(0); }
}
