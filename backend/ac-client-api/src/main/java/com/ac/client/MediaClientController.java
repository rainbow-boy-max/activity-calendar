package com.ac.client;
import com.ac.crypto.CipherProvider;
import com.ac.domain.OssSupport;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
public class MediaClientController {
  private final OssSupport oss;
  public MediaClientController(JdbcTemplate db, CipherProvider crypto,
      @Value("${ac.media.dir:/app/media-data}") String mediaDir) {
    this.oss = new OssSupport(db, crypto, mediaDir); }
  @GetMapping("/api/c/media/item/{id}")
  public ResponseEntity<byte[]> get(@PathVariable String id) {
    Map<String,Object> r = oss.resolveForRead(id);
    if (r == null) return ResponseEntity.status(404).body(new byte[0]);
    if (r.get("redirect") != null) {
      return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, String.valueOf(r.get("redirect")))
          .header("Cache-Control", "private, max-age=1500").body(new byte[0]);
    }
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(String.valueOf(r.get("mime"))))
        .header("Cache-Control", "public, max-age=604800")
        .header("X-Content-Type-Options", "nosniff")
        .body((byte[]) r.get("data"));
  }
}
