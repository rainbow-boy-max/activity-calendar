package com.ac.admin;
/** 口令复杂度：≥10 位且含字母与数字（等保三级身份鉴别） */
final class PasswordPolicy {
  private PasswordPolicy() {}
  static String validate(String pw) {
    if (pw == null || pw.length() < 10) return "口令至少 10 位";
    if (!pw.matches(".*[A-Za-z].*") || !pw.matches(".*\\d.*")) return "口令须同时包含字母与数字";
    if ("password".equalsIgnoreCase(pw) || pw.contains("123456")) return "口令过于常见";
    return null; }
}
