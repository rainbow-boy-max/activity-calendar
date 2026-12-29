package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.domain.AnswerValidator;
import com.ac.domain.OssSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** C 端活动凭证：凭证表单拉取、材料上传（图片/视频）、凭证提交与进度查询 */
@RestController
public class VoucherClientController {
  private final JdbcTemplate db;
  private final CipherProvider cipher;
  private final OssSupport oss;
  private final ObjectMapper mapper = new ObjectMapper();
  private final com.ac.security.JwtService jwt;
  private final Map<String, List<Long>> rateMap = new java.util.concurrent.ConcurrentHashMap<>();
  public VoucherClientController(JdbcTemplate db, CipherProvider cipher, com.ac.security.JwtService jwt,
      @Value("${ac.media.dir:/app/media-data}") String mediaDir) {
    this.db = db; this.cipher = cipher; this.oss = new OssSupport(db, cipher, mediaDir); this.jwt = jwt; }


  private Map<String,Object> regForVoucher(String code, Map<String,Object> body, String auth) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid != null) {
      List<Map<String,Object>> acts = db.queryForList("SELECT id FROM act_activity WHERE code = ? AND deleted = 0", code);
      if (acts.isEmpty()) throw new BizException(4001, "活动不存在");
      long aid = ((Number) acts.get(0).get("id")).longValue();
      List<Map<String,Object>> regs = db.queryForList("SELECT id, status FROM reg_registration WHERE activity_id = ? AND user_id = ? AND deleted = 0 AND status NOT IN ('CANCELLED','REJECTED') ORDER BY created_at DESC LIMIT 1", aid, uid);
      if (!regs.isEmpty()) return regs.get(0);
      if (body.get("retrieveCode") == null) throw new BizException(3001, "请先完成活动报名后再提交或查看凭证");
    }
    return CAccountSupport.verifyRegAccess(db, cipher, code, str(body.get("retrieveCode")), str(body.get("phoneTail4")));
  }

  private boolean rateOk(String ip) {
    long now = System.currentTimeMillis();
    List<Long> l = rateMap.computeIfAbsent(ip, k -> new ArrayList<>());
    synchronized (l) {
      l.removeIf(t -> now - t > 600_000);
      if (l.size() >= 40) return false;
      l.add(now); return true; }
  }

  @PostMapping("/api/c/media/upload")
  public ApiResponse<Object> upload(@RequestParam("file") MultipartFile file, HttpServletRequest req) {
    String ip = req.getHeader("X-Real-IP") != null ? req.getHeader("X-Real-IP") : req.getRemoteAddr();
    if (!rateOk(ip)) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "上传过于频繁，请稍后再试");
    String ct = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
    Set<String> allow = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif", "image/bmp", "video/mp4", "video/quicktime", "video/x-m4v", "video/webm", "application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-powerpoint", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "application/zip", "application/x-zip-compressed", "application/x-rar-compressed", "application/vnd.rar", "text/plain", "application/octet-stream");
    if (!allow.contains(ct)) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅支持上传图片、视频或常用附件（jpg/png/webp/gif/mp4/mov/pdf/doc/docx/xls/xlsx/ppt/pptx/zip/rar/txt）");
    if (file.getSize() > 20 * 1024 * 1024) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "单个文件不能超过 20MB");
    try {
      String url = oss.upload(file.getBytes(), ct);
      Map<String,Object> ok = new LinkedHashMap<>();
      ok.put("url", url); ok.put("size", file.getSize()); ok.put("mime", ct); ok.put("name", file.getOriginalFilename() == null ? "" : file.getOriginalFilename());
      return ApiResponse.ok(ok);
    } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "上传失败：" + e.getMessage()); }
  }

  @GetMapping("/api/c/activities/{code}/voucher-form")
  public ApiResponse<Object> voucherForm(@PathVariable String code) {
    List<Map<String,Object>> a = db.queryForList("SELECT voucher_enabled, voucher_form_id, voucher_window, voucher_need_approved, start_at, end_at, recur_enabled, session_minutes, rest_minutes, auto_next, reg_start_at, reg_end_at FROM act_activity WHERE code = ? AND deleted = 0", code);
    if (a.isEmpty()) return ApiResponse.fail(4001, "活动不存在");
    int enabled = ((Number) a.get(0).get("voucher_enabled")).intValue();
    Object vfid = a.get(0).get("voucher_form_id");
    List<Object> fields = new ArrayList<>();
    if (enabled == 1 && vfid != null) {
      try {
        String sch = db.queryForObject("SELECT schema::text FROM form_lib WHERE id = ?", String.class, ((Number) vfid).longValue());
        JsonNode arr = mapper.readTree(sch).get("fields");
        if (arr != null && arr.isArray()) for (JsonNode f : arr) fields.add(mapper.convertValue(f, Map.class));
      } catch (Exception ignored) {} }
    String win = String.valueOf(a.get(0).getOrDefault("voucher_window", "AFTER_REG"));
    boolean needAp = num(a.get(0).get("voucher_need_approved")) == 1;
    String winErr = voucherWindowError(a.get(0), win);
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("enabled", enabled == 1); out.put("fields", fields);
    out.put("windowMode", win); out.put("needApproved", needAp);
    out.put("windowOpen", winErr == null);
    out.put("windowHint", winErr != null ? winErr : ("ACTIVITY_TIME".equals(win) ? "提交窗口：仅限正式活动时间窗口内提交" : "提交窗口：报名成功后至活动结束均可提交") + (needAp ? "；且须报名审核通过后提交" : ""));
    return ApiResponse.ok(out); }

  @PostMapping("/api/c/vouchers/view")
  public ApiResponse<Object> view(@RequestBody Map<String,Object> body, @RequestHeader(value="Authorization", required=false) String auth) {
    String code = String.valueOf(body.get("activityCode"));
    Map<String,Object> reg = regForVoucher(code, body, auth);
    long rid = ((Number) reg.get("id")).longValue();
    List<Map<String,Object>> r = db.queryForList("SELECT status, data_enc, review_note, updated_at, edit_count FROM voucher_submission WHERE registration_id = ?", rid);
    List<Map<String,Object>> actRows = db.queryForList("SELECT voucher_edit_enabled, voucher_edit_max FROM act_activity WHERE code = ? AND deleted = 0", code);
    int editEn = actRows.isEmpty() ? 1 : ((Number) actRows.get(0).getOrDefault("voucher_edit_enabled", 1)).intValue();
    int editMax = actRows.isEmpty() ? 1 : ((Number) actRows.get(0).getOrDefault("voucher_edit_max", 1)).intValue();
    if (r.isEmpty()) {
      Map<String,Object> none = new LinkedHashMap<>();
      none.put("status", "NONE"); none.put("data", Map.of()); none.put("reviewNote", "");
      none.put("editEnabled", editEn == 1); none.put("editMax", editMax); none.put("editUsed", 0); none.put("editRemaining", editMax);
      none.put("canEdit", true); none.put("editHint", "");
      return ApiResponse.ok(none); }
    Map<String,Object> row = r.get(0);
    Map<String,Object> data = new LinkedHashMap<>();
    try { data = mapper.readValue(new String(cipher.open((String) row.get("data_enc"), "voucher.data"), StandardCharsets.UTF_8), Map.class); } catch (Exception ignored) {}
    Map<String,Object> out = new LinkedHashMap<>();
    out.put("status", row.get("status")); out.put("data", data);
    out.put("reviewNote", row.get("review_note") == null ? "" : String.valueOf(row.get("review_note")));
    String st = String.valueOf(row.get("status"));
    int used = ((Number) row.getOrDefault("edit_count", 0)).intValue();
    int remaining = Math.max(0, editMax - used);
    boolean isRejected = "REJECTED".equals(st);
    boolean canEdit = isRejected || (editEn == 1 && remaining > 0);
    String hint;
    if (isRejected) hint = "凭证被驳回，可修改后重新提交（重新提交后需管理员再次审核，不占用修改次数）";
    else if (editEn != 1) hint = "该活动已关闭已上传凭证的修改，当前凭证不可再修改";
    else if (remaining <= 0) hint = "凭证修改次数已用完（共可修改 " + editMax + " 次），当前凭证不可再修改";
    else hint = "修改后需管理员重新审核，还可修改 " + remaining + " 次（最多 " + editMax + " 次）";
    out.put("editEnabled", editEn == 1); out.put("editMax", editMax); out.put("editUsed", used); out.put("editRemaining", remaining);
    out.put("canEdit", canEdit); out.put("editHint", hint);
    return ApiResponse.ok(out); }

  @PostMapping("/api/c/vouchers")
  public ApiResponse<Object> submit(@RequestBody Map<String,Object> body, @RequestHeader(value="Authorization", required=false) String auth) {
    String code = String.valueOf(body.get("activityCode"));
    List<Map<String,Object>> a = db.queryForList("SELECT id, voucher_enabled, voucher_form_id, status, voucher_window, voucher_need_approved, voucher_edit_enabled, voucher_edit_max, start_at, end_at, recur_enabled, session_minutes, rest_minutes, auto_next, reg_start_at, reg_end_at FROM act_activity WHERE code = ? AND deleted = 0", code);
    if (a.isEmpty()) return ApiResponse.fail(4001, "活动不存在");
    Map<String,Object> act = a.get(0);
    if (((Number) act.get("voucher_enabled")).intValue() != 1) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该活动未开启凭证上传");
    Object vfid = act.get("voucher_form_id");
    if (vfid == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该活动暂未配置凭证表单");
    Map<String,Object> reg = regForVoucher(code, body, auth);
    long rid = ((Number) reg.get("id")).longValue();
    long aid = ((Number) act.get("id")).longValue();
    if (num(act.get("voucher_need_approved")) == 1 && !"APPROVED".equals(String.valueOf(reg.get("status"))))
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "需报名审核通过后才能提交凭证（当前报名状态为待审核，请耐心等待或联系管理员）");
    String winMode = String.valueOf(act.getOrDefault("voucher_window", "AFTER_REG"));
    String winErr = voucherWindowError(act, winMode);
    if (winErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, winErr);

    Map<String,String> data = CAccountSupport.stringMap(body.get("data"));
    String sch = db.queryForObject("SELECT schema::text FROM form_lib WHERE id = ?", String.class, ((Number) vfid).longValue());
    List<String> errs = new ArrayList<>(new AnswerValidator().validate(sch, data));
    errs.addAll(MediaAnswerValidator.validate(db, sch, data, mapper));
    if (!errs.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, String.join("; ", errs));

    List<Map<String,Object>> cur = db.queryForList("SELECT id, status, edit_count FROM voucher_submission WHERE registration_id = ? FOR UPDATE", rid);
    int editInc = 0;
    if (!cur.isEmpty()) {
      String cst = String.valueOf(cur.get(0).get("status"));
      if (!"REJECTED".equals(cst)) {
        if (num(act.get("voucher_edit_enabled")) != 1)
          return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该活动已关闭已上传凭证的修改，不可重复修改");
        int editMax = act.get("voucher_edit_max") == null ? 1 : ((Number) act.get("voucher_edit_max")).intValue();
        int used = cur.get(0).get("edit_count") == null ? 0 : ((Number) cur.get(0).get("edit_count")).intValue();
        if (used >= editMax) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "凭证修改次数已用完（最多可修改 " + editMax + " 次）");
        editInc = 1;
      }
    }
    String enc;
    try { enc = cipher.seal(mapper.writeValueAsString(data).getBytes(StandardCharsets.UTF_8), "voucher.data"); }
    catch (Exception e) { return ApiResponse.fail(ErrorCode.SYSTEM.code, "凭证序列化失败"); }
    boolean isResubmit = !cur.isEmpty();
    if (!isResubmit) {
      long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
      db.update("INSERT INTO voucher_submission(id, activity_id, registration_id, data_enc, status) VALUES (?,?,?,?, 'PENDING')", id, aid, rid, enc);
    } else {
      db.update("UPDATE voucher_submission SET data_enc = ?, status = 'PENDING', review_note = NULL, reviewed_by = NULL, reviewed_at = NULL, edit_count = edit_count + ?, updated_at = now() WHERE registration_id = ?", enc, editInc, rid); }
    return ApiResponse.ok(Map.of("status", "PENDING", "message", isResubmit ? "凭证已重新提交，请等待管理员再次审核" : "凭证已提交，请等待管理员审核")); }

  private static long num(Object o) { return o instanceof Number n ? n.longValue() : 0L; }
  private static long msOf(Object v) { return v instanceof java.sql.Timestamp t ? t.getTime() : num(v); }
  /** 校验凭证提交的时间窗口；返回 null 表示当前在时间窗口内 */
  private static String voucherWindowError(Map<String,Object> act, String winMode) {
    if (!"ACTIVITY_TIME".equals(winMode)) {
      long now = System.currentTimeMillis(), totalEnd = msOf(act.get("end_at"));
      if (totalEnd > 0 && now >= totalEnd) return "活动已结束，凭证提交已关闭（提交窗口为报名成功后至活动结束）";
      return null;
    }
    long now = System.currentTimeMillis();
    long s = msOf(act.get("start_at")), e = msOf(act.get("end_at"));
    if (num(act.get("recur_enabled")) == 1) {
      Integer sm = act.get("session_minutes") == null ? null : Integer.valueOf((int) num(act.get("session_minutes")));
      Integer rm = Integer.valueOf((int) num(act.get("rest_minutes")));
      Long rs = act.get("reg_start_at") == null ? null : Long.valueOf(msOf(act.get("reg_start_at")));
      Long re = act.get("reg_end_at") == null ? null : Long.valueOf(msOf(act.get("reg_end_at")));
      com.ac.domain.ActivityCycle.CycleInfo ci = com.ac.domain.ActivityCycle.compute(true, s, e, rs, re, sm, rm, num(act.getOrDefault("auto_next", 1)) == 1, now);
      if (ci.inSession) return null;
      java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("MM-dd HH:mm");
      return "当前不在正式活动场次时间内（下一场/当前场时段为 " + sdf.format(new java.util.Date(ci.curStartMs)) + " 至 " + sdf.format(new java.util.Date(ci.curEndMs)) + "），请在该时段内提交凭证";
    }
    if (now < s || now >= e) {
      java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm");
      return "凭证提交窗口为正式活动时间（" + sdf.format(new java.util.Date(s)) + " 至 " + sdf.format(new java.util.Date(e)) + "），当前不在可提交时段内";
    }
    return null;
  }
  private static String str(Object v) { return v == null ? null : String.valueOf(v); }
}
