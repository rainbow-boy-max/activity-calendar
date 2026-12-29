package com.ac.client;
import com.ac.common.ApiResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/sites")
public class PublicSiteController {
  private final JdbcTemplate db;
  public PublicSiteController(JdbcTemplate db) { this.db = db; }
  @GetMapping("")
  public ApiResponse<Object> list() {
    return ApiResponse.ok(db.queryForList("SELECT id, name, site_url, guide_text FROM site_def WHERE status = 1 ORDER BY sort, id"));
  }
}
