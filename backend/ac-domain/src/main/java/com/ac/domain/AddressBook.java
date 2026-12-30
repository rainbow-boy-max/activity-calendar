package com.ac.domain;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/** 中国省市区县+邮编离线库（来源 tombcato/china-zipcode-data，MIT 许可，见 THIRD-PARTY-china-zipcode-LICENSE.txt）。
 *  结构：[[省名, [[市名, [[区县名, 6位邮编], ...]], ...]], ...] */
public final class AddressBook {
  private AddressBook() {}
  private static final List<List<Object>> REGIONS;
  static {
    List<List<Object>> data = List.of();
    try (InputStream in = AddressBook.class.getResourceAsStream("/address-cn.json")) {
      if (in != null) data = new ObjectMapper().readValue(in, List.class);
    } catch (Exception ignored) {}
    REGIONS = data;
  }
  @SuppressWarnings("unchecked")
  public static List<List<Object>> regions() { return REGIONS; }

  public static String zipOf(String province, String city, String district) {
    if (province == null || city == null || district == null) return null;
    for (List<Object> p : REGIONS) {
      if (!province.equals(str(p.get(0))) || !(p.get(1) instanceof List<?> cs)) continue;
      for (Object co : cs) {
        if (!(co instanceof List<?> c)) continue;
        if (!city.equals(str(c.get(0))) || !(c.get(1) instanceof List<?> ds)) continue;
        for (Object doo : ds) {
          if (!(doo instanceof List<?> d)) continue;
          if (district.equals(str(d.get(0)))) return str(d.get(1));
        }
      }
    }
    return null; }

  public static boolean validRegion(String province, String city, String district) { return zipOf(province, city, district) != null; }
  private static String str(Object o) { return o == null ? "" : String.valueOf(o); }
}
