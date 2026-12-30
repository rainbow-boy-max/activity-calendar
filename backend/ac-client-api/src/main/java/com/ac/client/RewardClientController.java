package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.domain.HtmlSanitizer;
import com.ac.security.JwtService;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** C 端「我的奖励」：查看已获得的虚拟奖励内容与实物奖励快递单号（仅能查看本人奖励） */
@RestController
@RequestMapping("/api/c/rewards")
public class RewardClientController {
  private final JdbcTemplate db;
  private final JwtService jwt;
  public RewardClientController(JdbcTemplate db, JwtService jwt) { this.db = db; this.jwt = jwt; }

  @GetMapping("/mine")
  public ApiResponse<Object> mine(@RequestHeader(value = "Authorization", required = false) String auth) {
    Long uid = CAccountSupport.resolveUserId(jwt, db, auth);
    if (uid == null) return ApiResponse.fail(ErrorCode.UNAUTHORIZED.code, ErrorCode.UNAUTHORIZED.message);
    List<Map<String,Object>> out = new ArrayList<>();
    for (Map<String,Object> r : db.queryForList("SELECT g.*, a.title AS activity_title, a.code AS activity_code FROM reward_grant g LEFT JOIN act_activity a ON a.id = g.activity_id WHERE g.user_id = ? ORDER BY g.created_at DESC LIMIT 100", uid)) {
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("id", String.valueOf(r.get("id")));
      m.put("activityId", r.get("activity_id") == null ? "" : String.valueOf(r.get("activity_id")));
      m.put("activityTitle", r.get("activity_title") == null ? "活动" : String.valueOf(r.get("activity_title")));
      m.put("activityCode", r.get("activity_code") == null ? "" : String.valueOf(r.get("activity_code")));
      m.put("rewardType", String.valueOf(r.get("reward_type")));
      m.put("rewardName", String.valueOf(r.get("reward_name")));
      m.put("contentHtml", HtmlSanitizer.clean(r.get("content_html") == null ? "" : String.valueOf(r.get("content_html"))));
      m.put("trackingNo", r.get("tracking_no") == null ? "" : String.valueOf(r.get("tracking_no")));
      m.put("status", String.valueOf(r.get("status")));
      m.put("createdAt", r.get("created_at") instanceof Timestamp t ? t.toInstant().toString() : String.valueOf(r.get("created_at")));
      m.put("shippedAt", r.get("shipped_at") instanceof Timestamp t ? t.toInstant().toString() : "");
      out.add(m);
    }
    return ApiResponse.ok(out); }
}
