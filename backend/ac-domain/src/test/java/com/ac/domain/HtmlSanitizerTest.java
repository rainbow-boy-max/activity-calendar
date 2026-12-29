package com.ac.domain;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class HtmlSanitizerTest {
  @Test void keepsImgWidthHeightForEditorResize() {
    String cleaned = HtmlSanitizer.clean("<p>hi</p><img src=\"/api/c/media/item/0123456789abcdef0123456789abcdef\" width=\"420\" alt=\"图\">");
    assertTrue(cleaned.contains("width=\"420\""), "宽度属性应保留: " + cleaned);
    assertTrue(cleaned.contains("src=\"/api/c/media/item/0123456789abcdef0123456789abcdef\""), cleaned);
  }
  @Test void blocksJavascriptProtocolOnImgAndLink() {
    String cleaned = HtmlSanitizer.clean("<img src=\"javascript:alert(1)\"><a href=\"javascript:alert(2)\">x</a>");
    assertFalse(cleaned.contains("javascript:"), cleaned);
  }
  @Test void stripsScriptAndEventHandlers() {
    String cleaned = HtmlSanitizer.clean("<p onclick=\"alert(1)\">x</p><script>alert(2)</script><img src=\"x\" onerror=\"alert(3)\">");
    assertFalse(cleaned.contains("script")); assertFalse(cleaned.contains("onclick")); assertFalse(cleaned.contains("onerror"));
  }
}
