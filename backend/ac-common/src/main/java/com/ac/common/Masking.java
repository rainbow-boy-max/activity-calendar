package com.ac.common;
public final class Masking {
  private Masking(){}
  public static String phone(String v){ if(v==null||v.length()<11) return null; return v.substring(0,3)+"****"+v.substring(7); }
  public static String name(String v){ if(v==null||v.isEmpty()) return null; if(v.length()==1) return v; return v.substring(0,1)+"*".repeat(v.length()-1); }
  public static String idCard(String v){ if(v==null||v.length()<15) return null; return v.substring(0,6)+"*".repeat(v.length()-10)+v.substring(v.length()-4); }
}
