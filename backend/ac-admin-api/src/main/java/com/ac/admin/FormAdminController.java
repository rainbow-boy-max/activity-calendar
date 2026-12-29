package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.FormSchemaValidator;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/b/forms")
public class FormAdminController {
  private final FormStore store;
  private final ActivityStore activities;
  private final AuditWriter audit;
  private final FormSchemaValidator validator = new FormSchemaValidator();
  public FormAdminController(FormStore store, ActivityStore activities, AuditWriter audit) {
    this.store = store; this.activities = activities; this.audit = audit; }
  @PutMapping("/{activityId}")
  @Requires("form:write")
  public ApiResponse<Map<String,Object>> save(@PathVariable long activityId, @RequestBody Map<String,Object> body, HttpServletRequest req) {
    if (activities.byId(activityId) == null) return ApiResponse.fail(ErrorCode.NOT_FOUND.code, "活动不存在");
    String schema = ((String) body.get("schema"));
    List<String> errors = validator.validate(schema == null ? "" : schema);
    if (!errors.isEmpty()) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "Schema 校验失败: " + String.join("; ", errors));
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    long id = store.save(activityId, schema, Long.parseLong(p.userId()));
    audit.write(Long.parseLong(p.userId()), p.role(), "form:save", "form", String.valueOf(id), 0, ip(req), null, null);
    return ApiResponse.ok(store.latest(activityId)); }
  @GetMapping("/{activityId}")
  @Requires("activity:read")
  public ApiResponse<Map<String,Object>> latest(@PathVariable long activityId) {
    Map<String,Object> t = store.latest(activityId);
    return t == null ? ApiResponse.fail(ErrorCode.NOT_FOUND.code, "该活动尚无表单") : ApiResponse.ok(t); }
  private static String ip(HttpServletRequest req) { String x = req.getHeader("X-Real-IP");
    return x != null ? x : req.getRemoteAddr(); }
}
