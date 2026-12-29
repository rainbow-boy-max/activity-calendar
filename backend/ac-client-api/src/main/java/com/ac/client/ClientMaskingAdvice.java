package com.ac.client;
import com.ac.common.ApiResponse;
import com.ac.common.MaskSanitizer;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/** C 端出口强制脱敏：没有任何豁免注解（C 端永不提供 reveal） */
@RestControllerAdvice(basePackages = "com.ac.client")
public class ClientMaskingAdvice implements ResponseBodyAdvice<Object> {
  @Override public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) { return true; }
  @Override public Object beforeBodyWrite(Object body, MethodParameter returnType, org.springframework.http.MediaType contentType,
      Class<? extends HttpMessageConverter<?>> converterType, ServerHttpRequest request, ServerHttpResponse response) {
    if (!(body instanceof ApiResponse<?> ar) || request.getURI().getPath().startsWith("/actuator")) return body;
    ((ApiResponse) ar).setData(MaskSanitizer.sanitize(ar.getData()));
    return ar; }
}
