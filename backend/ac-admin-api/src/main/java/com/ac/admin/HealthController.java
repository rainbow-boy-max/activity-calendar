package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.crypto.CipherProvider;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
@RestController
@RequestMapping("/api/b")
public class HealthController {
  private final CipherProvider crypto;
  public HealthController(CipherProvider crypto){ this.crypto=crypto; }
  @GetMapping("/health") public ApiResponse<Map<String,Object>> health() {
    Map<String,Object> m = new LinkedHashMap<>();
    m.put("app","ac-admin-api"); m.put("time", System.currentTimeMillis());
    m.put("cipher","SM4-GCM"); m.put("keyVersion", crypto.currentKeyVersion());
    m.put("selfTest", crypto.digest("ac".getBytes(StandardCharsets.UTF_8)).length() == 64);
    return ApiResponse.ok(m);
  }
}
