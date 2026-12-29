package com.ac.domain;
public class IllegalTransitionException extends RuntimeException {
  public final String from; public final String to;
  public IllegalTransitionException(String from, String to) { super("illegal transition"); this.from = from; this.to = to; }
}
