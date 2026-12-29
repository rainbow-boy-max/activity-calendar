package com.ac.admin;
import com.ac.common.ApiResponse;
import com.ac.common.MaskSanitizer;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** 后台出口强制脱敏：默认所有 /api/b/ 的 ApiResponse.data 过 MaskSanitizer；仅 @AllowPlain 方法豁免 */
@RestControllerAdvice(basePackages = "com.ac.admin")
public class MaskingResponseAdvice implements ResponseBodyAdvice<Object> {
  @Override public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) { return true; }
  @Override public Object beforeBodyWrite(Object body, MethodParameter returnType, org.springframework.http.MediaType contentType,
      Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request, ServerHttpResponse response) {
    if (!(body instanceof ApiResponse<?> ar) || request.getURI().getPath().startsWith("/actuator")) return body;
    if (returnType.hasMethodAnnotation(AllowPlain.class)) return body;
    ((ApiResponse) ar).setData(MaskSanitizer.sanitize(ar.getData()));
    return ar; }
}
