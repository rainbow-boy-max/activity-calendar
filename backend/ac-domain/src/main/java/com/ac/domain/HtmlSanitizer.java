package com.ac.domain;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;

/** 富文本白名单清洗：防 XSS（script/iframe/on* 属性/ javascript: 协议一律剥离），保留排版与图片标签 */
public class HtmlSanitizer {
  private static final Safelist SAFE = Safelist.relaxed()
      .addTags("h1", "h2", "h3", "hr", "figure", "figcaption")
      .addAttributes("img", "src", "alt", "title", "width", "height")
      .addAttributes("p", "class")
      .addAttributes("a", "target", "rel")
      .addProtocols("img", "src", "http", "https")
      .addProtocols("a", "href", "http", "https", "mailto");
  public static String clean(String html) {
    if (html == null || html.isBlank()) return "";
    return Jsoup.clean(html, SAFE);
  }
}
