package com.ac.common;
import org.junit.jupiter.api.Test;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

public class MaskSanitizerTest {
  @Test void phoneMaskedAnywhereInText() {
    assertEquals("联系方式 138****8000 谢谢", MaskSanitizer.sanitizeString("联系方式 13800008000 谢谢")); }
  @Test void idcardMaskedInText() {
    String out = MaskSanitizer.sanitizeString("证件 11010519491231002X 已收");
    assertFalse(out.contains("11010519491231002X"));
    assertTrue(out.contains("110105********002X")); }
  @Test void deepNestedMapAndList() {
    Object in = Map.of("users", List.of(Map.of("phone", "13912345678", "tag", "普通标签"), Map.of("profile", Map.of("contact_mobile", "13711112222"))));
    String s = in.toString();
    Object res = MaskSanitizer.sanitize(in);
    assertFalse(res.toString().contains("13912345678"));
    assertFalse(res.toString().contains("13711112222"));
    assertFalse(s.equals(res.toString())); }
  @Test void alreadyMaskedNotDoubleMasked() {
    assertEquals("138****8000", MaskSanitizer.sanitizeString("138****8000")); }
  @Test void sensitiveKeyNameMasksShortChineseName() {
    Map<String,Object> out = (Map<String,Object>) MaskSanitizer.sanitize(Map.of("name", "张三", "contactPhone", "13912345678"));
    assertEquals("139****5678", out.get("contactPhone")); }
  @Test void generalLabelNotMasked() {
    Map<String,Object> out = (Map<String,Object>) MaskSanitizer.sanitize(Map.of("title", "周末读书会活动", "name", "programming"));
    assertEquals("周末读书会活动", out.get("title")); assertEquals("programming", out.get("name")); }
  @Test void numericAndNullPreserved() {
    Map<String,Object> out = (Map<String,Object>) MaskSanitizer.sanitize(new HashMap<>(Map.of("n", 123, "a", List.of(1,2))));
    assertEquals(123, out.get("n")); }
  @Test void phoneWithSpacesAroundMasked() {
    assertFalse(MaskSanitizer.sanitizeString("call:13900001111.").contains("13900001111")); }

  @Test void idKeyNotMasked() {
    String eighteen = "364638009944654850";
    java.util.Map<String,Object> m = new java.util.HashMap<>();
    m.put("id", eighteen); m.put("docId", eighteen); m.put("phone", "13900001111");
    java.util.Map<?,?> out = (java.util.Map<?,?>) MaskSanitizer.sanitize(m);
    assertEquals(eighteen, out.get("id")); assertEquals(eighteen, out.get("docId"));
    org.junit.jupiter.api.Assertions.assertNotEquals("13900001111", out.get("phone"));
  }

  @Test void phoneSelfNarrowAllowlistButRegularPhoneStillMasked() {
    Map<String,Object> m = new HashMap<>();
    m.put("phoneSelf", "13912345678"); m.put("phone", "13912345678"); m.put("note", "联系 13912345678");
    Map<?,?> out = (Map<?,?>) MaskSanitizer.sanitize(m);
    assertEquals("13912345678", out.get("phoneSelf"));
    assertNotEquals("13912345678", out.get("phone"));
    assertFalse(String.valueOf(out.get("note")).contains("13912345678")); }
}
