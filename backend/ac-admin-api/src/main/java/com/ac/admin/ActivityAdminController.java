package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.ActivityStateMachine;
import com.ac.domain.IllegalTransitionException;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/b")
public class ActivityAdminController {
  private final ActivityStore store;
  private final FormLibStore formLibStore;
  private final ActivityExtraStore extra;
  private final AuditWriter audit;
  private final ActivityStateMachine sm = new ActivityStateMachine();
  private final JdbcTemplate db;
  public ActivityAdminController(ActivityStore store, FormLibStore formLibStore, ActivityExtraStore extra, AuditWriter audit, JdbcTemplate db) {
    this.store = store; this.formLibStore = formLibStore; this.extra = extra; this.audit = audit; this.db = db; }

  /** 头图允许：空 / 本站已上传媒体（/api/c/media/item/...）/ https 图床直链（CSP img-src 允许 https:） */
  private static String coverUrlError(String cover) {
    if (cover == null || cover.isBlank()) return null;
    String c = cover.trim();
    if (c.startsWith("/api/c/media/item/")) return null;
    if (c.matches("(?i)^https://[^\\s\"'<>]{4,1500}$")) return null;
    return "头图链接必须为 https:// 开头的图床图片直链（可先上传到本站图床，或粘贴外链）";
  }

  private static String rewardErr(boolean enabled, String type, String name) {
    if (!enabled) return null;
    if (!"VIRTUAL".equals(type) && !"PHYSICAL".equals(type)) return "奖励类型仅支持虚拟奖励（VIRTUAL）或实物奖励（PHYSICAL）";
    if (name == null || name.isBlank() || name.length() > 64) return "请填写奖励名称（1-64 个字）";
    return null; }
  private static boolean boolVal(Object o) { return Boolean.TRUE.equals(o) || "true".equalsIgnoreCase(String.valueOf(o)); }

  private long uid(HttpServletRequest req) { AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal"); return Long.parseLong(p.userId()); }
  private String role(HttpServletRequest req) { return ((AdminPrincipal) req.getAttribute("principal")).role(); }

  @SuppressWarnings("unchecked")
  private List<Long> longList(Object o) {
    List<Long> out = new ArrayList<>();
    if (o instanceof List<?> list) for (Object x : list) {
      if (x != null && !String.valueOf(x).isBlank()) { try { out.add(Long.parseLong(String.valueOf(x))); } catch (NumberFormatException ex) { throw new IllegalArgumentException("包含无效的 ID 参数：" + x); } } }
    return out; }

  @PostMapping("/activities")
  @Requires("activity:create")
  public ApiResponse<Map<String,Object>> create(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    String title = str(body, "title"), summary = str(body, "summary");
    Object quota = body.get("quota");
    if (title == null || title.isBlank() || quota == null || Integer.parseInt(String.valueOf(quota)) <= 0)
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "标题和正数名额必填");
    String coverErr = coverUrlError(str(body, "coverUrl"));
    if (coverErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, coverErr);
    boolean rwEn = boolVal(body.get("rewardEnabled"));
    String rwType = str(body, "rewardType") == null || str(body, "rewardType").isBlank() ? "VIRTUAL" : str(body, "rewardType").trim();
    String rwName = str(body, "rewardName") == null ? "" : str(body, "rewardName").trim();
    String rwErr = rewardErr(rwEn, rwType, rwName);
    if (rwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, rwErr);
    String scopeType = str(body, "scopeType");
    if (!"PUBLIC".equals(scopeType) && !"SITE".equals(scopeType))
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "创建活动必须先选择是否为站点专属活动（无站点活动或站点专属活动）");
    String ruleErr = extra.validateRules(body, null);
    if (ruleErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, ruleErr);
    long id = store.create(title, summary, str(body,"coverUrl"), str(body,"location"), str(body,"contentHtml"),
        Integer.parseInt(String.valueOf(quota)), str(body,"startAt"), str(body,"endAt"), str(body,"regStartAt"), str(body,"regEndAt"), str(body,"category"), uid(req));
    store.setReward(id, rwEn ? 1 : 0, rwType, rwName);
    String err = extra.applyScopeAndSites(id, scopeType, longList(body.get("siteIds")));
    if (err != null) { db_cleanup(id); return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err); }
    if (body.get("categoryId") != null) {
      String ce = extra.applyCategory(id, body.get("categoryId"), null);
      if (ce != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, ce); }
    // 新建活动时可直接选择表单库中已有报名表单绑定；未选择（formTemplateId 为空）则按默认逻辑自动创建基础报名表单
    Long chosenFormId = null;
    String ftRaw = str(body, "formTemplateId");
    if (ftRaw != null && !ftRaw.isBlank() && !"null".equals(ftRaw) && !"__AUTO__".equals(ftRaw)) {
      try { chosenFormId = Long.parseLong(ftRaw.trim()); } catch (NumberFormatException ex) { db_cleanup(id); return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "所选报名表单 ID 非法"); }
      Map<String,Object> frow = formLibStore.byId(chosenFormId);
      if (frow == null) { db_cleanup(id); return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "所选报名表单不存在"); }
      if (!"REGISTER".equals(String.valueOf(frow.get("kind")))) { db_cleanup(id); return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "只能绑定「报名表单」类型的表单作为活动报名表单"); }
      store.bindForm(id, chosenFormId);
    } else {
      boolean defaultForm = !Boolean.FALSE.equals(body.get("defaultForm"));
      if (defaultForm) {
        String def = "{\"fields\":[{\"key\":\"name\",\"label\":\"真实姓名\",\"type\":\"text\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":true},{\"key\":\"phone\",\"label\":\"联系手机号\",\"type\":\"phone\",\"sensitiveLevel\":\"SENSITIVE\",\"required\":true}]}";
        long flid = formLibStore.create("基础报名表单（" + title + "）", def, uid(req));
        store.bindForm(id, flid); } }
    extra.applyRules(id, body);
    if (Boolean.TRUE.equals(body.get("voucherEnabled"))) {
      Long vfSel = body.get("voucherFormId") == null || String.valueOf(body.get("voucherFormId")).isBlank() ? null : Long.valueOf(String.valueOf(body.get("voucherFormId")));
      String ve = extra.applyVoucherSafe(id, true, vfSel, uid(req), str(body,"voucherWindow"), body.get("voucherNeedApproved") == null ? null : Boolean.valueOf(String.valueOf(body.get("voucherNeedApproved"))));
      if (ve != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, ve); }
    audit.write(uid(req), role(req), "activity:create", "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }
  private void db_cleanup(long id) { store.deleteDraft(id); }

  @PutMapping("/activities/{id}")
  @Requires("activity:update")
  public ApiResponse<Map<String,Object>> update(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    String status = store.statusOf(id);
    if (status == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, ErrorCode.NOT_FOUND.message);
    Map<String,Object> cur = store.byId(id);
    if ("ARCHIVED".equals(status)) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "已归档活动不可编辑");
    int quota = body.get("quota") == null ? ((Number) cur.get("quota_total")).intValue() : Integer.parseInt(String.valueOf(body.get("quota")));
    if (quota < ((Number) cur.get("quota_used")).intValue()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "总名额不能小于已报名人数");
    String scopeType = str(body,"scopeType") != null ? str(body,"scopeType") : String.valueOf(cur.get("scope_type"));
    List<Long> siteIds = body.containsKey("siteIds") ? longList(body.get("siteIds")) : parseSiteIds(cur.get("site_ids_json"));
    String err = extra.applyScopeAndSites(id, scopeType, siteIds);
    if (err != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err);
    String rErr = extra.validateRules(body, cur);
    if (rErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, rErr);
    boolean rwEn = body.containsKey("rewardEnabled") ? boolVal(body.get("rewardEnabled")) : ((Number) cur.getOrDefault("reward_enabled", 0)).intValue() == 1;
    String rwType = str(body, "rewardType") != null && !str(body, "rewardType").isBlank() ? str(body, "rewardType").trim() : String.valueOf(cur.getOrDefault("reward_type", "VIRTUAL"));
    String rwName = str(body, "rewardName") != null ? str(body, "rewardName").trim() : String.valueOf(cur.getOrDefault("reward_name", ""));
    String rwErr = rewardErr(rwEn, rwType, rwName);
    if (rwErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, rwErr);
    String newCover = str(body, "coverUrl") != null ? str(body, "coverUrl") : (String) cur.get("cover_url");
    String coverErr = coverUrlError(newCover);
    if (coverErr != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, coverErr);
    Long updateChosenFormId = null; boolean rebindForm = body.containsKey("formTemplateId");
    if (rebindForm) {
      String ftRaw = str(body, "formTemplateId");
      if (ftRaw != null && !ftRaw.isBlank() && !"null".equals(ftRaw) && !"__AUTO__".equals(ftRaw)) {
        try { updateChosenFormId = Long.parseLong(ftRaw.trim()); } catch (NumberFormatException ex) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "所选报名表单 ID 非法"); }
        Map<String,Object> frow = formLibStore.byId(updateChosenFormId);
        if (frow == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "所选报名表单不存在");
        if (!"REGISTER".equals(String.valueOf(frow.get("kind")))) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "只能绑定「报名表单」类型的表单作为活动报名表单");
      }
    }
    store.updateBasic(id,
        str(body,"title") != null ? str(body,"title") : (String) cur.get("title"),
        str(body,"summary") != null ? str(body,"summary") : (String) cur.get("summary"),
        str(body,"coverUrl") != null ? str(body,"coverUrl") : (String) cur.get("cover_url"),
        str(body,"location") != null ? str(body,"location") : (String) cur.get("location"),
        body.containsKey("contentHtml") ? str(body,"contentHtml") : (String) cur.get("content_html"),
        quota,
        body.containsKey("startAt") ? str(body,"startAt") : (String) cur.get("start_at"),
        body.containsKey("endAt") ? str(body,"endAt") : (String) cur.get("end_at"),
        body.containsKey("regStartAt") ? str(body,"regStartAt") : (String) cur.get("reg_start_at"),
        body.containsKey("regEndAt") ? str(body,"regEndAt") : (String) cur.get("reg_end_at"),
        str(body,"category") != null ? str(body,"category") : (String) cur.get("category"));
    if (body.get("categoryId") != null) {
      String ce = extra.applyCategory(id, body.get("categoryId"), null);
      if (ce != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, ce); }
    if (rebindForm) store.bindForm(id, updateChosenFormId);
    store.setReward(id, rwEn ? 1 : 0, rwType, rwName);
    if (body.keySet().stream().anyMatch(k -> k.startsWith("recur") || k.equals("autoNext") || k.startsWith("limit") || k.startsWith("sessionMinutes") || k.startsWith("restMinutes") || k.startsWith("cycleReg") || k.startsWith("regEdit") || k.startsWith("voucherEdit"))) extra.applyRulesMerged(id, body, cur);
    if (body.containsKey("voucherEnabled") || body.containsKey("voucherWindow") || body.containsKey("voucherNeedApproved")) {
      Long vf = body.get("voucherFormId") == null ? null : Long.valueOf(String.valueOf(body.get("voucherFormId")));
      Boolean needAp = body.get("voucherNeedApproved") == null ? null : Boolean.valueOf(String.valueOf(body.get("voucherNeedApproved")));
      String ve = extra.applyVoucherSafe(id, Boolean.TRUE.equals(body.get("voucherEnabled")), vf, uid(req), str(body,"voucherWindow"), needAp);
      if (ve != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, ve); }
    audit.write(uid(req), role(req), "activity:update", "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  /** 管理员为已满活动补充名额：只增加 quota_total（不动 quota_used），并触发 updated_at 使 SSE 通知 C 端刷新 */
  @PostMapping("/activities/{id}/quota")
  @Requires("activity:update")
  public ApiResponse<Object> addQuota(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    String st = store.statusOf(id);
    if (st == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在或已删除");
    if ("ARCHIVED".equals(st) || "ENDED".equals(st)) return ApiResponse.fail(ErrorCode.FORBIDDEN.code, "已结束或已归档活动不可补充名额");
    long add;
    try { add = Long.parseLong(String.valueOf(body.get("addQuota"))); } catch (Exception e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "补充名额需为整数"); }
    if (add < 1 || add > 100000) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "单次补充名额需在 1-100000 之间");
    db.update("UPDATE act_activity SET quota_total = quota_total + ?, updated_at = now() WHERE id = ? AND deleted = 0", add, id);
    audit.write(uid(req), role(req), "activity:quota-add", "activity", String.valueOf(id), 0, ip(req), null, "{\"addQuota\":" + add + "}");
    return ApiResponse.ok(store.byId(id));
  }

  @PutMapping("/activities/{id}/bind-form")
  @Requires("activity:update")
  public ApiResponse<Map<String,Object>> bindForm(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (store.byId(id) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    String fid = str(body, "formId");
    Long formLibId = null;
    if (fid != null && !fid.isBlank() && !"null".equals(fid)) {
      try { formLibId = Long.parseLong(fid); } catch (NumberFormatException ex) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "formId 非法"); }
      if (formLibStore.byId(formLibId) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "所选表单在表单库中不存在"); }
    store.bindForm(id, formLibId);
    audit.write(uid(req), role(req), "activity:bind_form", "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  @GetMapping("/activities/{id}/member-docs")
  @Requires("activity:read")
  public ApiResponse<Object> getMemberDocs(@PathVariable long id) {
    if (store.byId(id) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    return ApiResponse.ok(extra.listMemberDocs(id)); }

  @PutMapping("/activities/{id}/member-docs")
  @Requires("activity:update")
  public ApiResponse<Object> bindMemberDocs(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (store.byId(id) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    try {
      String err = extra.replaceMemberDocs(id, longList(body.get("docIds")));
      if (err != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err);
    } catch (DataIntegrityViolationException e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "绑定失败：单个活动最多绑定 5 个内容"); } catch (IllegalArgumentException e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    audit.write(uid(req), role(req), "activity:bind_docs", "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  @PutMapping("/activities/{id}/voucher")
  @Requires("activity:update")
  public ApiResponse<Object> setVoucher(@PathVariable long id, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (store.byId(id) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    boolean enabled = Boolean.TRUE.equals(body.get("enabled")) || Boolean.TRUE.equals(body.get("voucherEnabled"));
    Long formId = body.get("voucherFormId") == null || String.valueOf(body.get("voucherFormId")).isBlank() ? null : Long.valueOf(String.valueOf(body.get("voucherFormId")));
    Boolean needAp = body.get("voucherNeedApproved") == null ? null : Boolean.valueOf(String.valueOf(body.get("voucherNeedApproved")));
    String err = extra.applyVoucherSafe(id, enabled, formId, uid(req), str(body,"voucherWindow"), needAp);
    if (err != null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, err);
    audit.write(uid(req), role(req), "activity:voucher_config", "activity", String.valueOf(id), 0, ip(req), String.valueOf(enabled), null);
    return ApiResponse.ok(store.byId(id)); }

  @PostMapping("/activities/{id}/{action}")
  @Requires("activity:publish")
  public ApiResponse<Map<String,Object>> transition(@PathVariable long id, @PathVariable String action, HttpServletRequest req) {
    String from = store.statusOf(id);
    if (from == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, ErrorCode.NOT_FOUND.message);
    String to = switch (action) { case "publish" -> "PUBLISHED"; case "unpublish" -> "UNPUBLISHED";
        case "end" -> "ENDED"; case "archive" -> "ARCHIVED"; default -> null; };
    if (to == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "未知动作");
    try { sm.require(from, to); } catch (IllegalTransitionException e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "状态不允许 " + from + " -> " + to); }
    store.setStatus(id, to);
    audit.write(uid(req), role(req), "activity:" + action, "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.byId(id)); }

  @DeleteMapping("/activities/{id}")
  @Requires("activity:update")
  public ApiResponse<Object> deleteActivity(@PathVariable long id, HttpServletRequest req) {
    String err = extra.softDeleteActivity(id);
    if (err != null) return ApiResponse.fail(err.contains("不存在") ? ErrorCode.NOT_FOUND.code : ErrorCode.BAD_PARAM.code, err);
    audit.write(uid(req), role(req), "activity:delete", "activity", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(Map.of("deleted", true)); }

  @GetMapping("/activities")
  @Requires("activity:read")
  public ApiResponse<List<Map<String,Object>>> list(@RequestParam(required = false) String status) {
    return ApiResponse.ok(store.list(status, 100, 0)); }
  @GetMapping("/activities/{id}")
  @Requires("activity:read")
  public ApiResponse<Map<String,Object>> get(@PathVariable long id) {
    Map<String,Object> a = store.byId(id);
    return a == null ? ApiResponse.fail(ErrorCode.NOT_FOUND.code, ErrorCode.NOT_FOUND.message) : ApiResponse.ok(a); }
  private static List<Long> parseSiteIds(Object sj) {
    List<Long> out = new ArrayList<>();
    if (sj != null) { String raw = String.valueOf(sj).replace("[", "").replace("]", "").replace(" ", ""); for (String part : raw.split(",")) if (!part.isBlank()) try { out.add(Long.parseLong(part)); } catch (Exception ignored) {} }
    return out; }
  private static String str(Map<String,Object> m, String k) { Object v = m.get(k); return v == null ? null : String.valueOf(v); }
  private static String ip(HttpServletRequest req) { String x = req.getHeader("X-Real-IP"); return x != null ? x : req.getRemoteAddr(); }
}
