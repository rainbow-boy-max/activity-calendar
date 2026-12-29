package com.ac.domain;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

/** 富文本白名单清洗：防 XSS（script/iframe/on* 属性/ javascript: 协议一律剥离），保留排版与图片标签 */
public class HtmlSanitizer {
  private static final Safelist SAFE = Safelist.relaxed()
      .addTags("h1", "h2", "h3", "hr", "figure", "figcaption")
      .addAttributes("img", "src", "alt", "title", "width", "height")
      .addAttributes("p", "class")
      .addAttributes("a", "target", "rel", "class", "data-ext-doc", "data-ext-title", "data-ext-platform")
      .addProtocols("img", "src", "http", "https")
      .addProtocols("a", "href", "http", "https", "mailto")
      .preserveRelativeLinks(true);
  public static String clean(String html) {
    if (html == null || html.isBlank()) return "";
    // 以占位 baseUri 做协议校验后仍保留相对链接（/api/c/media/item/...），同时继续拦截 javascript: 等危险协议
    return Jsoup.clean(html, "https://sanitizer.invalid/", SAFE);
  }
}
