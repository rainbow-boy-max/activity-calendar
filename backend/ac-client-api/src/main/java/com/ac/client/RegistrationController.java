
package com.ac.client;
import com.ac.common.ApiResponse;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
@RestController
public class RegistrationController {
  private final RegistrationStore store;
  public RegistrationController(RegistrationStore store) { this.store = store; }
  @GetMapping("/api/c/activities/{code}/form")
  public ApiResponse<Object> form(@PathVariable String code) { return ApiResponse.ok(store.formSchema(code)); }
  @PostMapping("/api/c/registrations")
  public ApiResponse<Object> submit(@RequestBody Map<String,Object> body, @RequestHeader(value="Authorization", required=false) String auth) {
    String code = String.valueOf(body.get("activityCode"));
    @SuppressWarnings("unchecked") Map<String,Object> answers = (Map<String,Object>) body.get("answers");
    if (answers == null) throw new BizException(1001, "answers 必填");
    @SuppressWarnings("unchecked")
    Map<String,Object> shipping = body.get("shipping") instanceof Map<?,?> m ? (Map<String,Object>) m : null;
    return ApiResponse.ok(store.submit(code, answers, auth, shipping)); }
  @GetMapping("/api/c/registrations/by-code")
  public ApiResponse<Object> query(@RequestParam String retrieveCode, @RequestParam String phoneTail4) {
    return ApiResponse.ok(store.queryByCode(retrieveCode, phoneTail4)); }
  @PostMapping("/api/c/registrations/by-code/cancel")
  public ApiResponse<Object> cancel(@RequestBody Map<String,Object> body) {
    return ApiResponse.ok(store.cancelByCode(String.valueOf(body.get("retrieveCode")), String.valueOf(body.get("phoneTail4")))); }
  @PutMapping("/api/c/registrations/by-code")
  public ApiResponse<Object> update(@RequestBody Map<String,Object> body) {
    @SuppressWarnings("unchecked") Map<String,Object> answers = (Map<String,Object>) body.get("answers");
    return ApiResponse.ok(store.updateByCode(String.valueOf(body.get("retrieveCode")), String.valueOf(body.get("phoneTail4")), answers)); }
}

