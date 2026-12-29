package com.ac.client;
import com.ac.common.ApiResponse;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/c/categories")
public class PublicCategoryController {
  private final JdbcTemplate db;
  public PublicCategoryController(JdbcTemplate db) { this.db = db; }
  @GetMapping("/nodes")
  public ApiResponse<Object> nodes() {
    return ApiResponse.ok(db.queryForList("SELECT id, name, parent_id AS \"parentId\", COALESCE(sort,0) AS sort FROM act_category WHERE COALESCE(status,1) = 1 AND COALESCE(scope,'ACTIVITY') = 'ACTIVITY' ORDER BY COALESCE(sort,0), id")); }
  @GetMapping("")
  public ApiResponse<List<String>> list() {
    return ApiResponse.ok(db.queryForList("SELECT name FROM act_category WHERE COALESCE(scope,'ACTIVITY') = 'ACTIVITY' ORDER BY sort, id", String.class)); }
}