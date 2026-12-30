
package com.ac.client;
import com.ac.common.ErrorCode;
import com.ac.domain.AddressBook;
import com.ac.crypto.CipherProvider;
import com.ac.crypto.Sm2Envelope;
import com.ac.domain.AnswerValidator;
import com.ac.domain.RegistrationPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

/** 报名核心：事务内行锁扣名额 + Schema 校验 + 敏感答案 SM4-GCM + blind index + 出口掩码 */
@Repository
public class RegistrationStore {
  private final JdbcTemplate db;
  private final TransactionTemplate tx;
  private final CipherProvider crypto;
  private final Sm2Envelope sm2;
  private final AnswerValidator validator = new AnswerValidator();
  private final ObjectMapper mapper = new ObjectMapper();
  private final com.ac.security.JwtService jwt;
  private final java.security.SecureRandom rnd = new java.security.SecureRandom();
  public RegistrationStore(JdbcTemplate db, org.springframework.transaction.PlatformTransactionManager tm,
                           CipherProvider crypto, Sm2Envelope sm2, com.ac.security.JwtService jwt) {
    this.db = db; this.tx = new TransactionTemplate(tm); this.crypto = crypto; this.sm2 = sm2; this.jwt = jwt; }

  public Map<String,Object> formSchema(String code) {
    List<Map<String,Object>> a = db.queryForList("SELECT id FROM act_activity WHERE code = ? AND status = 'PUBLISHED' AND deleted = 0", code);
    if (a.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND.code, "活动不存在或未发布");
    long aid = ((Number) a.get(0).get("id")).longValue();
    List<String> schemas = db.queryForList("SELECT fl.schema::text FROM act_activity a JOIN form_lib fl ON fl.id = a.form_template_id WHERE a.id = ?", String.class, aid);
    if (schemas.isEmpty()) throw new BizException(4001, "该活动暂未开放报名表单");
    try { return Map.of("fields", mapper.readTree(schemas.get(0)).get("fields")); }
    catch (Exception e) { throw new BizException(ErrorCode.SYSTEM.code, "schema 解析失败"); }
  }

  public Map<String,Object> submit(String code, Map<String,Object> rawAnswers) { return submit(code, rawAnswers, null, null); }
  public Map<String,Object> submit(String code, Map<String,Object> rawAnswers, String auth) { return submit(code, rawAnswers, auth, null); }
  public Map<String,Object> submit(String code, Map<String,Object> rawAnswers, String auth, Map<String,Object> shippingIn) {
    Long cUserId = null;
    if (auth != null && auth.startsWith("Bearer ")) {
      try { com.ac.security.JwtService.Claims cl = jwt.parse(auth.substring(7), "c"); if (cl.sub != null) { Long uid = Long.valueOf(cl.sub); List<Integer> sts = db.queryForList("SELECT status FROM c_user WHERE id = ?", Integer.class, uid); if (!sts.isEmpty() && sts.get(0) == 1) cUserId = uid; } } catch (Exception ignored) {}
    }
    if (cUserId == null) throw new BizException(ErrorCode.UNAUTHORIZED.code, "请先登录或注册账号后再报名活动");
    final Long fUserId = cUserId;
    Map<String,String> answers = decodeAnswers(rawAnswers);
    return tx.execute(st -> {
      List<Map<String,Object>> acts = db.queryForList(
          "SELECT id, status, quota_total, quota_used, reg_start_at, reg_end_at, scope_type, start_at, end_at, recur_enabled, session_minutes, rest_minutes, cycle_reg_mode, auto_next, limit_enabled, limit_max, limit_scope, reward_enabled, reward_type FROM act_activity WHERE code = ? AND deleted = 0 FOR UPDATE", code);
      if (acts.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND.code, "活动不存在");
      Map<String,Object> a = acts.get(0);
      long aid = ((Number) a.get("id")).longValue();
      boolean isSiteAct = "SITE".equals(a.get("scope_type"));
      if (isSiteAct) {
        if (fUserId == null) throw new BizException(ErrorCode.UNAUTHORIZED.code, "该活动为站点专属活动，请先登录已绑定对应站点 ID 的用户账号后再报名");
        List<Long> uSites = db.queryForList("SELECT site_id FROM c_user_site WHERE user_id = ?", Long.class, fUserId);
        List<Long> aSites = db.queryForList("SELECT site_id FROM act_site_bind WHERE activity_id = ?", Long.class, aid);
        boolean overlap = uSites.stream().anyMatch(aSites::contains);
        if (!overlap) throw new BizException(ErrorCode.OUT_OF_SCOPE.code, "站点校验未通过：您账号绑定的站点与该站点专属活动要求的站点不一致，请在个人中心绑定对应站点"); }
      if (!"PUBLISHED".equals(a.get("status"))) throw new BizException(ErrorCode.REG_CLOSED.code, "活动未在报名期");
      long nowMs = System.currentTimeMillis();
      boolean isRecur = ((Number) a.getOrDefault("recur_enabled", 0)).intValue() == 1;
      long s0 = a.get("start_at") instanceof Timestamp t ? t.getTime() : nowMs, e0 = a.get("end_at") instanceof Timestamp t2 ? t2.getTime() : nowMs + 3600000L;
      Long regStartObj = a.get("reg_start_at") == null ? null : ((Timestamp) a.get("reg_start_at")).getTime();
      Long regEndObj = a.get("reg_end_at") == null ? null : ((Timestamp) a.get("reg_end_at")).getTime();
      Integer smObj = a.get("session_minutes") == null ? null : Integer.valueOf(((Number) a.get("session_minutes")).intValue());
      Integer rmObj = Integer.valueOf(a.get("rest_minutes") == null ? 0 : ((Number) a.get("rest_minutes")).intValue());
      com.ac.domain.ActivityCycle.CycleInfo ci = com.ac.domain.ActivityCycle.compute(isRecur, s0, e0, regStartObj, regEndObj,
          smObj, rmObj, ((Number) a.getOrDefault("auto_next", 1)).intValue() == 1, "PER_CYCLE".equals(String.valueOf(a.get("cycle_reg_mode"))), nowMs);
      if (ci.ended) throw new BizException(ErrorCode.REG_CLOSED.code, "活动已结束或周期已全部完成，报名通道已关闭");
      if (ci.regNotStarted) throw new BizException(ErrorCode.REG_CLOSED.code, "报名尚未开始，请在报名时间内报名");
      if (ci.regClosed) throw new BizException(ErrorCode.REG_CLOSED.code, ci.perCycleReg ? "该场次报名已截止（每期于开场前截止）" : "报名已截止，无法继续报名");
      final String curCycleKey = ci.key;
      int total = ((Number) a.get("quota_total")).intValue();
      int used = ((Number) a.get("quota_used")).intValue();
      if (total <= 0 || used >= total) throw new BizException(ErrorCode.QUOTA_FULL.code, "名额已满");
      boolean needsShip = ((Number) a.getOrDefault("reward_enabled", 0)).intValue() == 1 && "PHYSICAL".equals(String.valueOf(a.get("reward_type")));
      final String[] sh = new String[7];
      if (needsShip) {
        Map<String,Object> so = shippingIn == null ? Map.of() : shippingIn;
        String rn = so.get("receiver") == null ? "" : String.valueOf(so.get("receiver")).trim();
        String rp = so.get("phone") == null ? "" : String.valueOf(so.get("phone")).trim();
        String pv = so.get("province") == null ? "" : String.valueOf(so.get("province")).trim();
        String ct = so.get("city") == null ? "" : String.valueOf(so.get("city")).trim();
        String ds = so.get("district") == null ? "" : String.valueOf(so.get("district")).trim();
        String dt = so.get("detail") == null ? "" : String.valueOf(so.get("detail")).trim();
        String zp = so.get("postalCode") == null ? "" : String.valueOf(so.get("postalCode")).trim();
        if (rn.isEmpty() || rn.length() > 30) throw new BizException(ErrorCode.BAD_PARAM.code, "请填写实物奖励收件人姓名（1-30 字）");
        if (!rp.matches("1\\d{10}")) throw new BizException(ErrorCode.BAD_PARAM.code, "请填写正确的收件手机号（11 位）");
        String matchZip = AddressBook.zipOf(pv, ct, ds);
        if (matchZip == null) throw new BizException(ErrorCode.BAD_PARAM.code, "请选择有效的省 / 市 / 区县");
        if (zp.isEmpty()) zp = matchZip;
        if (!zp.matches("\\d{6}")) throw new BizException(ErrorCode.BAD_PARAM.code, "邮编需为 6 位数字（已按区县自动匹配，可修改）");
        if (dt.length() < 5 || dt.length() > 200) throw new BizException(ErrorCode.BAD_PARAM.code, "详细地址需为 5-200 字");
        sh[0] = rn; sh[1] = rp; sh[2] = pv; sh[3] = ct; sh[4] = ds; sh[5] = dt; sh[6] = zp;
      }
      List<Map<String,Object>> ts = db.queryForList(
          "SELECT fl.id, fl.version, fl.schema::text AS sch FROM act_activity a JOIN form_lib fl ON fl.id = a.form_template_id WHERE a.id = ?", aid);
      if (ts.isEmpty()) throw new BizException(4001, "该活动暂未开放报名表单");
      String schema = (String) ts.get(0).get("sch");
      long tid = ((Number) ts.get(0).get("id")).longValue();
      int ver = ((Number) ts.get(0).get("version")).intValue();
      List<String> errs = new ArrayList<>(validator.validate(schema, answers));
      errs.addAll(MediaAnswerValidator.validate(db, schema, answers, mapper));
      if (!errs.isEmpty()) throw new BizException(ErrorCode.BAD_PARAM.code, String.join("; ", errs));
      String phoneKey = findTypeKey(schema, "phone");
      String phone = phoneKey == null ? null : answers.get(phoneKey);
      if (phone == null) throw new BizException(ErrorCode.BAD_PARAM.code, "报名表必须包含手机号字段（用于取回核验）");
      String nameKey = answers.containsKey("name") ? "name" : findTypeKey(schema, "text");
      String name = nameKey != null ? answers.get(nameKey) : null;
      String pbidx = crypto.blindIndex(phone);
      boolean limEn = ((Number) a.getOrDefault("limit_enabled", 0)).intValue() == 1;
      int maxN = limEn ? ((Number) a.getOrDefault("limit_max", 1)).intValue() : 1;
      String scope = limEn && "TOTAL".equals(a.get("limit_scope")) ? "TOTAL" : (!isRecur ? "TOTAL" : "CYCLE");
      Long cnt = "CYCLE".equals(scope)
        ? db.queryForObject("SELECT count(*) FROM reg_registration WHERE activity_id = ? AND user_id = ? AND status NOT IN ('CANCELLED','REJECTED') AND deleted = 0 AND cycle_key = ?", Long.class, aid, fUserId, curCycleKey)
        : db.queryForObject("SELECT count(*) FROM reg_registration WHERE activity_id = ? AND user_id = ? AND status NOT IN ('CANCELLED','REJECTED') AND deleted = 0", Long.class, aid, fUserId);
      if (cnt != null && cnt >= maxN)
        throw new BizException(ErrorCode.DUPLICATE.code, "该账号参与次数已达上限（" + (isRecur && "CYCLE".equals(scope) ? "每期" : "累计") + "同一账号最多限报 " + maxN + " 次，您当前已有 " + cnt + " 次有效报名）");
      String retrieve = randomCode(10);
      long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
      db.update("INSERT INTO reg_registration(id, activity_id, template_id, template_version, channel, user_id, retrieve_code_hash, contact_phone_enc, contact_phone_bidx, contact_name_enc, cycle_key, status) VALUES (?,?,?,?,?,?,?,?,?,?,?,'PENDING')",
          id, aid, tid, ver, (fUserId == null ? "GUEST" : "C_USER"), fUserId, sha256Hex(retrieve), crypto.seal(phone.getBytes(StandardCharsets.UTF_8), "reg.phone"), pbidx,
          name == null ? null : crypto.seal(name.getBytes(StandardCharsets.UTF_8), "reg.name"), curCycleKey);
      writeAnswers(id, schema, answers);
      if (needsShip) {
        db.update("INSERT INTO reg_shipping_info(registration_id, activity_id, user_id, receiver_enc, phone_enc, phone_bidx, province, city, district, detail_enc, postal_code) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
            id, aid, fUserId, crypto.seal(sh[0].getBytes(StandardCharsets.UTF_8), "reg.shipping.receiver"), crypto.seal(sh[1].getBytes(StandardCharsets.UTF_8), "reg.shipping.phone"), crypto.blindIndex(sh[1]),
            sh[2], sh[3], sh[4], crypto.seal(sh[5].getBytes(StandardCharsets.UTF_8), "reg.shipping.detail"), sh[6]);
      }
      db.update("UPDATE act_activity SET quota_used = quota_used + 1, updated_at = now() WHERE id = ?", aid);
      db.update("INSERT INTO act_quota_ledger(activity_id, registration_id, delta, kind) VALUES (?,?,1,'GRAB')", aid, id);
      return Map.of("id", id, "retrieveCode", retrieve, "status", "PENDING");
    });
  }

  public Map<String,Object> queryByCode(String retrieveCode, String tail4) {
    return viewByCode(retrieveCode, tail4);
  }

  /** 校验报名信息是否允许修改（开关 / 截止时间 / 次数），返回 activity_id；须在事务内调用 */
  private long assertRegEditAllowed(long regId) {
    List<Map<String,Object>> regs = db.queryForList("SELECT activity_id, status, edit_count FROM reg_registration WHERE id = ? AND deleted = 0 FOR UPDATE", regId);
    if (regs.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND.code, "报名记录不存在");
    Map<String,Object> reg = regs.get(0);
    long aid = ((Number) reg.get("activity_id")).longValue();
    String regStatus = String.valueOf(reg.get("status"));
    if ("CANCELLED".equals(regStatus)) throw new BizException(ErrorCode.REG_CLOSED.code, "报名已取消，不可修改");
    Map<String,Object> act = db.queryForMap("SELECT status, reg_edit_enabled, reg_edit_max, reg_end_at, end_at FROM act_activity WHERE id = ?", aid);
    if (!"PUBLISHED".equals(act.get("status"))) throw new BizException(ErrorCode.REG_CLOSED.code, "活动已结束或下架，不可修改");
    if (((Number) act.getOrDefault("reg_edit_enabled", 1)).intValue() != 1) throw new BizException(ErrorCode.BAD_PARAM.code, "该活动已关闭报名信息修改");
    java.sql.Timestamp dl = (java.sql.Timestamp) (act.get("reg_end_at") != null ? act.get("reg_end_at") : act.get("end_at"));
    if (dl != null && System.currentTimeMillis() >= dl.getTime()) throw new BizException(ErrorCode.REG_CLOSED.code, "报名已截止，不能再修改报名信息");
    int maxE = ((Number) act.getOrDefault("reg_edit_max", 1)).intValue();
    int used = ((Number) reg.getOrDefault("edit_count", 0)).intValue();
    if (used >= maxE) throw new BizException(ErrorCode.BAD_PARAM.code, "报名信息修改次数已用完（最多可修改 " + maxE + " 次）");
    return aid;
  }

  public Map<String,Object> updateByCode(String retrieveCode, String tail4, Map<String,Object> rawAnswers) {
    Map<String,Object> v = viewByCode(retrieveCode, tail4);
    long id = ((Number) v.get("id")).longValue();
    Map<String,String> answers = decodeAnswers(rawAnswers);
    tx.execute(st -> {
      long aid = assertRegEditAllowed(id);
      List<Map<String,Object>> ts = db.queryForList("SELECT fl.schema::text AS sch FROM act_activity a JOIN form_lib fl ON fl.id = a.form_template_id WHERE a.id = ?", aid);
      if (ts.isEmpty()) throw new BizException(4001, "该活动暂未开放报名表单");
      String schema = (String) ts.get(0).get("sch");
      Map<String,String> merged = new LinkedHashMap<>();
      for (Map<String,Object> a : db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ?", id)) {
        String kind = (String) a.get("value_kind"), key = (String) a.get("field_key");
        if (kind != null && kind.equals("PHONE")) continue; // 手机号不可更换
        String pv = a.get("value_plain") != null ? (String) a.get("value_plain") : new String(crypto.open((String) a.get("value_enc"), "reg.answer"), StandardCharsets.UTF_8);
        merged.put(key, pv);
      }
      for (Map.Entry<String,String> e : answers.entrySet()) {
        if ("phone".equals(findTypeKey(schema, "phone")) && e.getKey().equals(findTypeKey(schema, "phone"))) continue;
        if (e.getValue() != null && !e.getValue().isBlank()) merged.put(e.getKey(), e.getValue());
      }
      List<String> errs = new ArrayList<>(validator.validate(schema, merged));
      errs.addAll(MediaAnswerValidator.validate(db, schema, merged, mapper));
      if (!errs.isEmpty()) throw new BizException(ErrorCode.BAD_PARAM.code, String.join("; ", errs));
      db.update("DELETE FROM reg_answer WHERE registration_id = ?", id);
      writeAnswers(id, schema, merged);
      db.update("UPDATE reg_registration SET updated_at = now(), version = version + 1, edit_count = edit_count + 1, status = 'PENDING', reject_reason = NULL WHERE id = ?", id);
      return null;
    });
    return viewByCode(retrieveCode, tail4);
  }

  public Map<String,Object> cancelByCode(String retrieveCode, String tail4) {
    Map<String,Object> v = viewByCode(retrieveCode, tail4);
    long id = ((Number) v.get("id")).longValue();
    return tx.execute(st -> {
      Map<String,Object> cur = db.queryForList("SELECT activity_id, status FROM reg_registration WHERE id = ? FOR UPDATE", id).get(0);
      long aid = ((Number) cur.get("activity_id")).longValue();
      if ("CANCELLED".equals(cur.get("status"))) return Map.of("status", "CANCELLED", "message", "已是取消状态");
      db.update("UPDATE reg_registration SET status = 'CANCELLED', updated_at = now() WHERE id = ?", id);
      db.update("UPDATE act_activity SET quota_used = GREATEST(quota_used - 1, 0) WHERE id = ?", aid);
      db.update("INSERT INTO act_quota_ledger(activity_id, registration_id, delta, kind) VALUES (?,?, -1, 'RELEASE')", aid, id);
      return Map.of("status", "CANCELLED", "message", "报名已取消并释放名额");
    });
  }
  private String plaintextByKind(String kind, long id) {
    List<String> es = db.queryForList("SELECT value_enc FROM reg_answer WHERE registration_id = ? AND value_kind = ?", String.class, id, kind);
    return es.isEmpty() ? null : new String(crypto.open(es.get(0), "reg.answer"), StandardCharsets.UTF_8);
  }

  private Map<String,Object> viewByCode(String retrieveCode, String tail4) {
    if (retrieveCode == null || tail4 == null) throw new BizException(ErrorCode.RETRIEVE_INVALID.code, "取回凭据无效");
    List<Map<String,Object>> rs = db.queryForList(
        "SELECT r.id, r.status, r.contact_phone_enc, r.created_at, a.title, a.code FROM reg_registration r JOIN act_activity a ON a.id = r.activity_id WHERE r.retrieve_code_hash = ? AND r.deleted = 0", sha256Hex(retrieveCode));
    if (rs.isEmpty()) throw new BizException(ErrorCode.RETRIEVE_INVALID.code, "取回凭据无效");
    Map<String,Object> r = rs.get(0);
    String phone = new String(crypto.open((String) r.get("contact_phone_enc"), "reg.phone"), StandardCharsets.UTF_8);
    if (!phone.endsWith(tail4)) throw new BizException(ErrorCode.RETRIEVE_INVALID.code, "取回凭据无效");
    long id = ((Number) r.get("id")).longValue();
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("id", id); out.put("status", r.get("status")); out.put("title", r.get("title")); out.put("code", r.get("code"));
    out.put("phone", RegistrationPolicy.mask("PHONE", phone));
    List<Map<String,Object>> ans = db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ? ORDER BY field_key", id);
    Map<String,String> masked = new LinkedHashMap<>();
    for (Map<String,Object> x : ans) {
      String kind = (String) x.get("value_kind");
      String plain = x.get("value_plain") != null ? (String) x.get("value_plain")
          : new String(crypto.open((String) x.get("value_enc"), "reg.answer"), StandardCharsets.UTF_8);
      masked.put((String) x.get("field_key"), RegistrationPolicy.mask(kind, plain)); }
    out.put("answers", masked);
    try {
      List<String> schRows = db.queryForList("SELECT fl.schema::text FROM form_lib fl JOIN act_activity a ON a.form_template_id = fl.id WHERE a.code = ?", String.class, String.valueOf(r.get("code")));
      String schema = schRows.isEmpty() ? "{\"fields\":[]}" : schRows.get(0);
      Map<String,String> labels = new LinkedHashMap<>();
      List<Map<String,Object>> editFields = new ArrayList<>();
      for (JsonNode f : mapper.readTree(schema).get("fields")) {
        String k = f.get("key").asText(), lbl = f.has("label") ? f.get("label").asText() : k, tp = f.get("type").asText();
        labels.put(k, lbl);
        if (!"phone".equals(tp)) {
          Map<String,Object> ef = new LinkedHashMap<>();
          ef.put("key", k); ef.put("label", lbl); ef.put("type", tp);
          if (f.has("options")) ef.put("options", mapper.convertValue(f.get("options"), List.class));
          editFields.add(ef);
        }
      }
      out.put("fieldLabels", labels);
      out.put("editableFields", editFields);
    } catch (Exception ignored) {}
    return out;
  }

  private void writeAnswers(long regId, String schema, Map<String,String> answers) {
    JsonNode fields;
    try { fields = mapper.readTree(schema).get("fields"); } catch (Exception e) { throw new BizException(9999, "schema 错误"); }
    for (JsonNode f : fields) {
      String key = f.get("key").asText(), type = f.get("type").asText();
      String val = answers.get(key);
      if (val == null || val.isBlank()) continue;
      String level = f.has("sensitiveLevel") ? f.get("sensitiveLevel").asText() : "GENERAL";
      boolean nameField = "name".equals(key) || (f.get("label") != null && f.get("label").asText().contains("\u59d3\u540d"));
      boolean sensitive = !"GENERAL".equals(level) || "phone".equals(type) || "idcard".equals(type) || nameField;
      String kind = "phone".equals(type) ? "PHONE" : "idcard".equals(type) ? "IDCARD" : sensitive ? "SENSITIVE" : "TEXT";
      if (sensitive) {
        db.update("INSERT INTO reg_answer(registration_id, field_key, value_kind, value_plain, value_enc, value_bidx, value_kv) VALUES (?,?,?,NULL,?,?,1)",
            regId, key, kind, crypto.seal(val.getBytes(StandardCharsets.UTF_8), "reg.answer"),
            ("PHONE".equals(kind) || "IDCARD".equals(kind)) ? crypto.blindIndex(val) : null);
      } else {
        db.update("INSERT INTO reg_answer(registration_id, field_key, value_kind, value_plain) VALUES (?,?,?,?)", regId, key, kind, val); } }
  }

  /** 支持 answers 值为明文字符串或 {cipher: base64} SM2 信封 */
  @SuppressWarnings("unchecked")
  public Map<String,String> decodeAnswers(Map<String,Object> raw) {
    Map<String,String> out = new HashMap<>();
    Sm2Envelope.KeyPair kp = sm2.keyOfDay(java.time.LocalDate.now());
    for (Map.Entry<String,Object> e : raw.entrySet()) {
      Object v = e.getValue();
      if (v instanceof Map<?,?> m && m.get("cipher") != null) {
        try { out.put(e.getKey(), new String(sm2.decrypt(String.valueOf(m.get("cipher")), kp.privateKey()), StandardCharsets.UTF_8)); }
        catch (Exception ex) { throw new BizException(ErrorCode.BAD_PARAM.code, "加密字段无法解析"); }
      } else if (v instanceof String s) { out.put(e.getKey(), s); }
      else if (v != null) { out.put(e.getKey(), String.valueOf(v)); }
    }
    return out;
  }
  private static String findTypeKey(String schema, String type) {
    try {
      for (JsonNode f : new ObjectMapper().readTree(schema).get("fields"))
        if (type.equals(f.get("type").asText())) return f.get("key").asText();
    } catch (Exception ignored) {}
    return null; }
  private String randomCode(int n) {
    String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; StringBuilder s = new StringBuilder();
    for (int i = 0; i < n; i++) s.append(abc.charAt(rnd.nextInt(abc.length()))); return s.toString(); }
  static String sha256Hex(String s) {
    try { return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
    catch (Exception e) { throw new IllegalStateException(e); } }

  /** 登录账号名下的报名记录（含历史同手机号未绑定 user_id 的报名自动归并到本账号） */
  public List<Map<String,Object>> listMine(long uid) {
    String phoneBidx = null;
    List<String> pb = db.queryForList("SELECT phone_bidx FROM c_user WHERE id = ?", String.class, uid);
    if (!pb.isEmpty()) phoneBidx = pb.get(0);
    if (phoneBidx != null) {
      db.update("UPDATE reg_registration SET user_id = ? WHERE user_id IS NULL AND contact_phone_bidx = ? AND deleted = 0", uid, phoneBidx); }
    List<Map<String,Object>> rows = db.queryForList(
      "SELECT r.id, r.created_at, a.start_at, a.end_at FROM reg_registration r JOIN act_activity a ON a.id = r.activity_id WHERE r.user_id = ? AND r.deleted = 0 ORDER BY r.created_at DESC LIMIT 200", uid);
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> row : rows) {
      long rid = ((Number) row.get("id")).longValue();
      Map<String,Object> v = buildRegView(rid);
      v.put("createdAt", row.get("created_at") instanceof Timestamp t ? t.toInstant().toString() : String.valueOf(row.get("created_at")));
      v.put("startAt", row.get("start_at") instanceof Timestamp t ? t.getTime() : 0);
      v.put("endAt", row.get("end_at") instanceof Timestamp t ? t.getTime() : 0);
      out.add(v); }
    return out; }

  public Map<String,Object> updateMine(long uid, long id, Map<String,Object> rawAnswers) {
    assertOwnedByUser(uid, id);
    applyUpdateInternal(id, rawAnswers);
    return buildRegView(id); }

  public Map<String,Object> cancelMine(long uid, long id) {
    assertOwnedByUser(uid, id);
    return tx.execute(st -> {
      Map<String,Object> cur = db.queryForList("SELECT activity_id, status FROM reg_registration WHERE id = ? FOR UPDATE", id).get(0);
      long aid = ((Number) cur.get("activity_id")).longValue();
      if ("CANCELLED".equals(cur.get("status"))) return Map.of("status", "CANCELLED", "message", "已是取消状态");
      db.update("UPDATE reg_registration SET status = 'CANCELLED', updated_at = now() WHERE id = ?", id);
      db.update("UPDATE act_activity SET quota_used = GREATEST(quota_used - 1, 0) WHERE id = ?", aid);
      db.update("INSERT INTO act_quota_ledger(activity_id, registration_id, delta, kind) VALUES (?,?, -1, 'RELEASE')", aid, id);
      return Map.of("status", "CANCELLED", "message", "报名已取消并释放名额"); });
  }

  private void assertOwnedByUser(long uid, long id) {
    List<Long> owners = db.queryForList("SELECT user_id FROM reg_registration WHERE id = ? AND deleted = 0", Long.class, id);
    if (owners.isEmpty() || owners.get(0) == null || owners.get(0) != uid)
      throw new BizException(ErrorCode.FORBIDDEN.code, "无权操作该报名记录");
  }

  private void applyUpdateInternal(long id, Map<String,Object> rawAnswers) {
    Map<String,String> answers = decodeAnswers(rawAnswers);
    tx.execute(st -> {
      long aid = assertRegEditAllowed(id);
      List<Map<String,Object>> ts = db.queryForList("SELECT fl.schema::text AS sch FROM act_activity a JOIN form_lib fl ON fl.id = a.form_template_id WHERE a.id = ?", aid);
      if (ts.isEmpty()) throw new BizException(4001, "该活动暂未开放报名表单");
      String schema = (String) ts.get(0).get("sch");
      Map<String,String> merged = new LinkedHashMap<>();
      for (Map<String,Object> a : db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ?", id)) {
        String kind = (String) a.get("value_kind"), key = (String) a.get("field_key");
        // 保留原手机号参与必填校验，下方禁止新值覆盖手机号
        String pv = a.get("value_plain") != null ? (String) a.get("value_plain") : new String(crypto.open((String) a.get("value_enc"), "reg.answer"), StandardCharsets.UTF_8);
        merged.put(key, pv);
      }
      for (Map.Entry<String,String> e : answers.entrySet()) {
        String phoneK = findTypeKey(schema, "phone");
        if (phoneK != null && e.getKey().equals(phoneK)) continue;
        if (e.getValue() != null && !e.getValue().isBlank()) merged.put(e.getKey(), e.getValue());
      }
      List<String> errs = new ArrayList<>(validator.validate(schema, merged));
      errs.addAll(MediaAnswerValidator.validate(db, schema, merged, mapper));
      if (!errs.isEmpty()) throw new BizException(ErrorCode.BAD_PARAM.code, String.join("; ", errs));
      db.update("DELETE FROM reg_answer WHERE registration_id = ?", id);
      writeAnswers(id, schema, merged);
      db.update("UPDATE reg_registration SET updated_at = now(), version = version + 1, edit_count = edit_count + 1, status = 'PENDING', reject_reason = NULL WHERE id = ?", id);
      return null;
    });
  }

  public Map<String,Object> buildRegView(long id) {
    List<Map<String,Object>> rs = db.queryForList(
      "SELECT r.id, r.status, r.activity_id, a.title, a.code, a.voucher_enabled FROM reg_registration r JOIN act_activity a ON a.id = r.activity_id WHERE r.id = ? AND r.deleted = 0", id);
    if (rs.isEmpty()) throw new BizException(ErrorCode.NOT_FOUND.code, "报名记录不存在");
    Map<String,Object> r = rs.get(0);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("id", ((Number) r.get("id")).longValue());
    out.put("activityId", ((Number) r.get("activity_id")).longValue());
    out.put("status", r.get("status")); out.put("title", r.get("title")); out.put("code", r.get("code"));
    out.put("voucherEnabled", ((Number) r.getOrDefault("voucher_enabled", 0)).intValue() == 1);
    List<Map<String,Object>> ans = db.queryForList("SELECT field_key, value_kind, value_plain, value_enc FROM reg_answer WHERE registration_id = ? ORDER BY field_key", id);
    Map<String,String> masked = new LinkedHashMap<>();
    for (Map<String,Object> x : ans) {
      String kind = (String) x.get("value_kind");
      String plain = x.get("value_plain") != null ? (String) x.get("value_plain")
          : new String(crypto.open((String) x.get("value_enc"), "reg.answer"), StandardCharsets.UTF_8);
      masked.put((String) x.get("field_key"), RegistrationPolicy.mask(kind, plain)); }
    out.put("answers", masked);
    try {
      List<String> schRows = db.queryForList("SELECT fl.schema::text FROM form_lib fl JOIN act_activity a ON a.form_template_id = fl.id WHERE a.code = ?", String.class, String.valueOf(r.get("code")));
      String schema = schRows.isEmpty() ? "{\"fields\":[]}" : schRows.get(0);
      Map<String,String> labels = new LinkedHashMap<>();
      List<Map<String,Object>> editFields = new ArrayList<>();
      for (JsonNode f : mapper.readTree(schema).get("fields")) {
        String k = f.get("key").asText(), lbl = f.has("label") ? f.get("label").asText() : k, tp = f.get("type").asText();
        labels.put(k, lbl);
        if (!"phone".equals(tp)) {
          Map<String,Object> ef = new LinkedHashMap<>();
          ef.put("key", k); ef.put("label", lbl); ef.put("type", tp);
          if (f.has("options")) ef.put("options", mapper.convertValue(f.get("options"), List.class));
          editFields.add(ef); } }
      out.put("fieldLabels", labels); out.put("editableFields", editFields);
    } catch (Exception ignored) { out.put("editableFields", List.of()); }
    try {
      Long aid = db.queryForObject("SELECT activity_id FROM reg_registration WHERE id = ?", Long.class, id);
      Map<String,Object> act = db.queryForMap("SELECT status, reg_edit_enabled, reg_edit_max, reg_end_at, end_at FROM act_activity WHERE id = ?", aid);
      Map<String,Object> reg = db.queryForMap("SELECT edit_count FROM reg_registration WHERE id = ?", id);
      int en = ((Number) act.getOrDefault("reg_edit_enabled", 1)).intValue(), maxE = ((Number) act.getOrDefault("reg_edit_max", 1)).intValue(), used = ((Number) reg.getOrDefault("edit_count", 0)).intValue();
      java.sql.Timestamp dl = (java.sql.Timestamp) (act.get("reg_end_at") != null ? act.get("reg_end_at") : act.get("end_at"));
      String regStatusNow = String.valueOf(out.get("status"));
      String reason = "";
      if (!"PUBLISHED".equals(act.get("status"))) reason = "活动已结束或下架，不可修改";
      else if ("CANCELLED".equals(regStatusNow)) reason = "报名已取消，不可修改";
      else if (en != 1) reason = "该活动已关闭报名信息修改";
      else if (dl != null && System.currentTimeMillis() >= dl.getTime()) reason = "报名已截止，不能再修改报名信息";
      else if (used >= maxE) reason = "报名信息修改次数已用完（共可修改 " + maxE + " 次）";
      out.put("editEnabled", en == 1); out.put("editMax", maxE); out.put("editUsed", used);
      out.put("editRemaining", Math.max(0, maxE - used)); out.put("editUntil", dl == null ? null : dl.getTime());
      out.put("canEdit", reason.isEmpty()); out.put("editReason", reason);
    } catch (Exception ignored3) {}
    return out; }

}
