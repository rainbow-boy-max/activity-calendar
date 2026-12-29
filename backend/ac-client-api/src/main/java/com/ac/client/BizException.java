
package com.ac.client;
public class BizException extends RuntimeException {
  public final int code;
  public BizException(int code, String msg) { super(msg); this.code = code; }
}

