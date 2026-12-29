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
  @Test void keepsExtDocLinkAttrs() {
    String cleaned = HtmlSanitizer.clean("<p><a class=\"ext-doc-link\" href=\"https://www.yuque.com/abc\" target=\"_blank\" rel=\"noopener noreferrer\" data-ext-doc=\"1\" data-ext-title=\"需求文档\" data-ext-platform=\"语雀\">📄 需求文档</a></p>");
    assertTrue(cleaned.contains("ext-doc-link"), cleaned);
    assertTrue(cleaned.contains("data-ext-doc=\"1\""), cleaned);
    assertTrue(cleaned.contains("data-ext-title=\"需求文档\""), cleaned);
    assertTrue(cleaned.contains("data-ext-platform=\"语雀\""), cleaned);
    assertTrue(cleaned.contains("https://www.yuque.com/abc"), cleaned);
  }
  @Test void stripsScriptAndEventHandlers() {
    String cleaned = HtmlSanitizer.clean("<p onclick=\"alert(1)\">x</p><script>alert(2)</script><img src=\"x\" onerror=\"alert(3)\">");
    assertFalse(cleaned.contains("script")); assertFalse(cleaned.contains("onclick")); assertFalse(cleaned.contains("onerror"));
  }
}
