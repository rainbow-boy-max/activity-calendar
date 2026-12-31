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
  @Test void keepsTypographyFontSizeColorUnderlineStyles() {
    String html = "<h2 style=\"color: #1D4ED8; font-size: 22px; font-family: 'Microsoft YaHei', Arial, sans-serif; text-align: center;\">标题</h2>"
        + "<p style=\"line-height: 1.8; font-weight: 700;\"><span style=\"color: #DC2626; font-size: 18px; text-decoration: underline;\">红色下划线</span><u>原生下划线</u><s>删除线</s></p>";
    String c = HtmlSanitizer.clean(html);
    assertTrue(c.contains("color: #DC2626"), c);
    assertTrue(c.contains("font-size: 18px"), c);
    assertTrue(c.contains("font-family"), c);
    assertTrue(c.contains("text-decoration: underline"), c);
    assertTrue(c.contains("<u>"), c);
    assertTrue(c.contains("<s>"), c);
    assertTrue(c.contains("<h2"), c);
  }
  @Test void keepsCardStylesAndStripsDangerousCss() {
    String html = "<div style=\"border: 2px dashed #6366F1; border-radius: 12px; padding: 18px; background-color: #F5F3FF; position: fixed; top: 0; z-index: 99999; background-image: url(javascript:alert(1));\">"
        + "<span style=\"font-size: expression(alert(1)); margin: -9999px; color: #4F46E5;\">CODE</span></div>"
        + "<img src=\"/api/c/media/item/abc123\" style=\"width: 420px;\">";
    String c = HtmlSanitizer.clean(html);
    assertTrue(c.contains("border: 2px dashed #6366F1"), c);
    assertTrue(c.contains("border-radius: 12px"), c);
    assertTrue(c.contains("background-color: #F5F3FF"), c);
    assertTrue(c.contains("color: #4F46E5"), c);
    assertTrue(c.contains("style=\"width: 420px\""), c);
    assertFalse(c.contains("position"), c);
    assertFalse(c.contains("z-index"), c);
    assertFalse(c.contains("url("), c);
    assertFalse(c.contains("expression"), c);
    assertFalse(c.contains("-9999"), c);
    assertFalse(c.contains("javascript"), c);
    assertTrue(c.contains("src=\"/api/c/media/item/abc123\""), c);
  }
}
