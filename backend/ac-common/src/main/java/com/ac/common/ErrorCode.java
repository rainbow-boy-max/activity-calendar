package com.ac.common;
public enum ErrorCode {
  OK(0,"ok"), BAD_PARAM(1001,"参数校验失败"), UNAUTHORIZED(2001,"未登录"), NEED_MFA(2002,"需要双因子"),
  FORBIDDEN(3001,"无权限"), OUT_OF_SCOPE(3002,"数据范围外"), INIT_REQUIRED(3003,"账号初始化未完成：请先修改口令并绑定双因子"), NOT_FOUND(4001,"资源不存在"),
  REG_CLOSED(4002,"不在报名期"), QUOTA_FULL(4003,"名额已满"), DUPLICATE(4004,"已报名"),
  CODE_INVALID(5001,"验证码错误"), RATE_LIMIT(5002,"操作过频"), RETRIEVE_INVALID(5003,"取回凭据无效"),
  KEY_UNAVAILABLE(6001,"密钥不可用"), SYSTEM(9999,"系统异常");
  public final int code; public final String message;
  ErrorCode(int c, String m){ this.code=c; this.message=m; }
}
