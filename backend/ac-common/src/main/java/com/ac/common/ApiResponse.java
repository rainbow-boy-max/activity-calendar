package com.ac.common;
public class ApiResponse<T> {
  private int code; private String message; private T data; private String traceId;
  public static <T> ApiResponse<T> ok(T data) { return build(0, "ok", data); }
  public static <T> ApiResponse<T> fail(int code, String msg) { return build(code, msg, null); }
  public static <T> ApiResponse<T> build(int c, String m, T d) { ApiResponse<T> r = new ApiResponse<>(); r.code=c; r.message=m; r.data=d; return r; }
  public int getCode(){return code;} public void setCode(int c){this.code=c;}
  public String getMessage(){return message;} public void setMessage(String m){this.message=m;}
  public T getData(){return data;} public void setData(T d){this.data=d;}
  public String getTraceId(){return traceId;} public void setTraceId(String t){this.traceId=t;}
}
