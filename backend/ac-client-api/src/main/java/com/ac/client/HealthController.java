package com.ac.client;
import com.ac.common.ApiResponse;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
@RestController
@RequestMapping("/api/c")
public class HealthController {
  @GetMapping("/health") public ApiResponse<Map<String,Object>> health() {
    return ApiResponse.ok(Map.of("app","ac-client-api","time",System.currentTimeMillis()));
  }
}
