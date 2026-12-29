package com.ac.domain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public class FormSchemaValidatorTest {
  private final FormSchemaValidator v = new FormSchemaValidator();
  @Test void validSchemaPasses() {
    String s = "{\"fields\":[{\"key\":\"name\",\"label\":\"name\",\"type\":\"text\",\"required\":true,\"sensitiveLevel\":\"SENSITIVE\"}," +
        "{\"key\":\"phone\",\"label\":\"phone\",\"type\":\"phone\",\"sensitiveLevel\":\"SENSITIVE\"}]}";
    assertTrue(v.validate(s).isEmpty()); }
  @Test void invalidJsonRejected() { assertEquals(1, v.validate("not json").size()); }
  @Test void emptyFieldsRejected() { assertFalse(v.validate("{\"fields\":[]}").isEmpty()); }
  @Test void missingFieldsRejected() { assertFalse(v.validate("{}").isEmpty()); }
  @Test void unknownTypeRejected() {
    assertFalse(v.validate("{\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"hologram\"}]}").isEmpty()); }
  @Test void duplicateKeysRejected() {
    String s = "{\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\",\"required\":true},{\"key\":\"a\",\"label\":\"A2\",\"type\":\"text\",\"required\":true}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("重复"))); }
  @Test void phoneCannotBeGeneral() {
    String s = "{\"fields\":[{\"key\":\"phone\",\"label\":\"p\",\"type\":\"phone\"}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("GENERAL"))); }
  @Test void idcardCannotBeGeneral() {
    String s = "{\"fields\":[{\"key\":\"idcard\",\"label\":\"i\",\"type\":\"idcard\"}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("GENERAL"))); }
  @Test void radioRequiresOptions() {
    String s = "{\"fields\":[{\"key\":\"size\",\"label\":\"s\",\"type\":\"radio\"}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("options"))); }
  @Test void radioWithOptionsPasses() {
    String s = "{\"fields\":[{\"key\":\"size\",\"label\":\"s\",\"type\":\"radio\",\"options\":[\"S\",\"M\"]}]}";
    assertTrue(v.validate(s).isEmpty()); }
  @Test void mediaFieldMustBeSensitive() {
    String s = "{\"fields\":[{\"key\":\"photo\",\"label\":\"p\",\"type\":\"image\"}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("SENSITIVE"))); }
  @Test void nameFieldCannotBeGeneral() { assertFalse(v.validate("{\"fields\":[{\"key\":\"name\",\"label\":\"姓名\",\"type\":\"text\"}]}").isEmpty()); }
  @Test void nameKeyCannotBeGeneral() { assertFalse(v.validate("{\"fields\":[{\"key\":\"name\",\"label\":\"n\",\"type\":\"text\"}]}").isEmpty()); }
  @Test void siteUidRequiresSiteId() {
    String s = "{\"fields\":[{\"key\":\"site_uid_x\",\"label\":\"Freeshare站点用户ID\",\"type\":\"site_uid\"}]}";
    assertTrue(v.validate(s).stream().anyMatch(e -> e.contains("siteId"))); }
  @Test void siteUidWithSiteIdPasses() {
    String s = "{\"fields\":[{\"key\":\"site_uid_900001\",\"label\":\"Freeshare站点用户ID\",\"type\":\"site_uid\",\"siteId\":\"900001\",\"siteName\":\"Freeshare 站点\",\"sensitiveLevel\":\"GENERAL\"}]}";
    assertTrue(v.validate(s).isEmpty(), String.join("; ", v.validate(s))); }
    @Test void badKeyRejected() {
    assertFalse(v.validate("{\"fields\":[{\"key\":\"Bad-Key\",\"label\":\"A\",\"type\":\"text\",\"required\":true}]}").isEmpty()); }
}
