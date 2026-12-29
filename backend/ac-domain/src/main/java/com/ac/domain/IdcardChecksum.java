package com.ac.domain;
/** GB 11643-1999 身份证校验位验证（18 位） */
public class IdcardChecksum {
  private static final int[] WEIGHTS = {7,9,10,5,8,4,2,1,6,3,7,9,10,5,8,4,2};
  private static final char[] CHECK = {'1','0','X','9','8','7','6','5','4','3','2'};
  public static boolean valid(String id) {
    if (id == null || id.length() != 18) return false;
    if (!id.substring(0, 17).matches("\\d{17}")) return false;
    int sum = 0;
    for (int i = 0; i < 17; i++) sum += (id.charAt(i) - '0') * WEIGHTS[i];
    return CHECK[sum % 11] == Character.toUpperCase(id.charAt(17)); }
}
