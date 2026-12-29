package com.ac.domain;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
public class AnswerValidatorTest {
  private final AnswerValidator v = new AnswerValidator();
  private static final String S = build();
  static String build() {
    ObjectMapper m = new ObjectMapper();
    ObjectNode root = m.createObjectNode();
    ArrayNode fields = root.putArray("fields");
    fields.addObject().put("key","name").put("label","n").put("type","text").put("required",true);
    fields.addObject().put("key","phone").put("label","p").put("type","phone").put("sensitiveLevel","SENSITIVE").put("required",true);
    fields.addObject().put("key","idc").put("label","i").put("type","idcard").put("sensitiveLevel","TOP");
    ObjectNode size = fields.addObject().put("key","size").put("label","s").put("type","radio");
    size.putArray("options").add("S").add("M");
    return root.toString(); }
  @Test void validPasses() { java.util.List<String> e = v.validate(S, Map.of("name","张三","phone","13800008000","size","M")); assertTrue(e.isEmpty(), e.toString()); }
  @Test void missingRequired() { assertFalse(v.validate(S, Map.of("name","张三")).isEmpty()); }
  @Test void badPhone() { assertFalse(v.validate(S, Map.of("name","a","phone","123")).isEmpty()); }
  @Test void optionWhitelist() { assertFalse(v.validate(S, Map.of("name","a","phone","13800008000","size","XXL")).isEmpty()); }
  @Test void overlongRejected() { assertFalse(v.validate(S, Map.of("name","x".repeat(501),"phone","13800008000")).isEmpty()); }
  @Test void idcardChecksumKnownValid() { assertTrue(IdcardChecksum.valid("11010519491231002X")); }
  @Test void idcardChecksumWrongRejected() { assertFalse(IdcardChecksum.valid("110105194912310021")); }
  @Test void idcardBadLength() { assertFalse(IdcardChecksum.valid("12345")); }
  @Test void phoneMask() { assertEquals("138****8000", RegistrationPolicy.mask("PHONE","13800008000")); }
  @Test void idcardMask() { assertEquals("110105********002X", RegistrationPolicy.mask("IDCARD","11010519491231002X")); }
  @Test void sensitiveMask() { assertEquals("张*", RegistrationPolicy.mask("SENSITIVE","张三")); }
}
