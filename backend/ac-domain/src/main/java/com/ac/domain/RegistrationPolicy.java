
package com.ac.domain;
import com.ac.common.Masking;
public class RegistrationPolicy {
  public static String mask(String kind, String plain) {
    if (plain == null) return null;
    return switch (kind) {
      case "PHONE" -> Masking.phone(plain);
      case "IDCARD" -> Masking.idCard(plain);
      case "SENSITIVE" -> plain.isEmpty() ? "" : plain.charAt(0) + "*".repeat(Math.max(1, plain.length() - 1));
      default -> plain; }; }
}

