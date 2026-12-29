package com.ac.security;

public class ForbiddenException extends RuntimeException {
  public final String role;
  public final String action;
  public ForbiddenException(String role, String action) { super("forbidden"); this.role = role; this.action = action; }
}
