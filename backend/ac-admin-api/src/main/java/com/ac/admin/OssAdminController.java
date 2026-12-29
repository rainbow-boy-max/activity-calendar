package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import com.ac.crypto.CipherProvider;
import com.ac.domain.OssSupport;
import com.ac.security.AdminPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/b")
public class OssAdminController {
  private final OssSupport oss;
  private final AuditWriter audit;
  public OssAdminController(JdbcTemplate db, CipherProvider crypto, AuditWriter audit,
      @Value("${ac.media.dir:/app/media-data}") String mediaDir) {
    this.oss = new OssSupport(db, crypto, mediaDir); this.audit = audit; }

  @GetMapping("/oss/config")
  public ApiResponse<Object> getConfig() { return ApiResponse.ok(oss.configForClient()); }

  @PutMapping("/oss/config")
  @Requires("config:write")
  public ApiResponse<Object> saveConfig(@RequestBody Map<String,Object> body, HttpServletRequest req) {
    oss.saveConfig(body);
    AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
    audit.write(Long.parseLong(p.userId()), p.role(), "oss:config:save", "oss", "1", 0, req.getRemoteAddr(), null, null);
    return ApiResponse.ok(oss.configForClient());
  }

  @PostMapping("/oss/test")
  @Requires("config:write")
  public ApiResponse<Object> test(HttpServletRequest req) {
    try {
      return ApiResponse.ok(Map.of("result", oss.testConnection(), "ok", true));
    } catch (Exception e) {
      String msg = e.getMessage() == null ? "连接失败" : e.getMessage();
      if (msg.length() > 200) msg = msg.substring(0, 200);
      return ApiResponse.fail(ErrorCode.SYSTEM.code, "连接测试失败：" + msg);
    }
  }

  @PostMapping("/media/upload")
  public ApiResponse<Object> upload(@RequestParam("file") MultipartFile file, HttpServletRequest req) {
    try {
      String ct = file.getContentType();
      if (ct == null || !ct.startsWith("image/"))
        return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "仅支持上传图片文件（jpg/png/webp/gif）");
      String url = oss.upload(file.getBytes(), ct);
      AdminPrincipal p = (AdminPrincipal) req.getAttribute("principal");
      audit.write(Long.parseLong(p.userId()), p.role(), "media:upload", "media", String.valueOf(file.getSize()), 0, req.getRemoteAddr(), null, null);
      return ApiResponse.ok(Map.of("url", url, "size", file.getSize()));
    } catch (IllegalArgumentException e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage());
    } catch (Exception e) {
      String m = e.getMessage() == null ? "上传失败" : e.getMessage();
      return ApiResponse.fail(ErrorCode.SYSTEM.code, "存储失败：" + (m.length() > 120 ? m.substring(0, 120) : m));
    }
  }
}
