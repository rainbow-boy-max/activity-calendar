package com.ac.domain;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Safelist;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 富文本白名单清洗：防 XSS（script/iframe/on* 属性/javascript: 协议/危险 CSS 一律剥离），
 * 同时保留 wangEditor 输出的字体、字号、颜色、下划线、对齐、边框圆角、安全间距等内联样式。
 */
public class HtmlSanitizer {
  private static final String[] STYLE_TAGS = {
    "p", "span", "div", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "ul", "ol", "li",
    "table", "thead", "tbody", "tr", "th", "td", "a", "img", "font"
  };
  private static final Safelist SAFE = Safelist.relaxed()
      .addTags("h1", "h2", "h3", "h4", "h5", "h6", "hr", "figure", "figcaption", "span", "u", "s", "strike", "del", "font")
      .addAttributes("img", "src", "alt", "title", "width", "height")
      .addAttributes("p", "class")
      .addAttributes("font", "color", "face", "size")
      .addAttributes("a", "target", "rel", "class", "data-ext-doc", "data-ext-title", "data-ext-platform")
      .addAttributes("td", "colspan", "rowspan")
      .addAttributes("th", "colspan", "rowspan")
      .addProtocols("img", "src", "http", "https")
      .addProtocols("a", "href", "http", "https", "mailto")
      .preserveRelativeLinks(true);

  static {
    for (String t : STYLE_TAGS) SAFE.addAttributes(t, "style");
  }

  private static final Pattern NUM_PX = Pattern.compile("^(?:\\d|[1-3]\\d|40)(?:px|em|rem|%)?(?: (?:\\d|[1-3]\\d|40)(?:px|em|rem|%)?){0,3}$");
  private static final Pattern COLOR_VAL = Pattern.compile("^(?:#[0-9a-fA-F]{3,8}|rgba?\\([0-9.,\\s]{3,40}\\)|[a-zA-Z]{3,20})$");
  private static final Pattern COLOR_WORD = Pattern.compile("^[a-zA-Z]{3,20}$");
  private static final Pattern FONT_FAMILY = Pattern.compile("^[\\u4e00-\\u9fa5a-zA-Z0-9 ,.'-]{1,100}$");
  private static final Pattern FONT_SIZE = Pattern.compile("^(?:[1-9]|[1-6][0-9]|72)(?:\\.\\d{1,2})?(?:px|em|rem|pt)$");
  private static final Pattern FONT_WEIGHT = Pattern.compile("^(?:normal|bold|bolder|lighter|[1-9]00)$");
  private static final Pattern FONT_STYLE = Pattern.compile("^(?:normal|italic|oblique)$");
  private static final Pattern TEXT_DECOR = Pattern.compile("^(?:none|underline|line-through|overline)(?: (?:none|underline|line-through|overline)){0,2}$");
  private static final Pattern TEXT_ALIGN = Pattern.compile("^(?:left|right|center|justify)$");
  private static final Pattern LINE_HEIGHT = Pattern.compile("^(?:0\\.[5-9]|[1-3](?:\\.\\d{1,2})?|[1-4]00%|[1-9]0%)$");
  private static final Pattern LETTER_SPACING = Pattern.compile("^(?:\\d{1,2}|\\d{1,2}\\.\\d{1,2})px$");
  private static final Pattern BORDER_RADIUS = Pattern.compile("^(?:\\d|[1-4]\\d|50)px(?: (?:\\d|[1-4]\\d|50)px){0,3}$");
  private static final Pattern BORDER_WIDTH = Pattern.compile("^(?:[1-9]|1[0-9])px$");
  private static final Pattern BORDER_STYLE = Pattern.compile("^(?:solid|dashed|dotted|none)$");
  private static final Pattern BORDER_SHORTHAND = Pattern.compile("^(?:[1-9]|1[0-9])px (?:solid|dashed|dotted|none) (?:#[0-9a-fA-F]{3,8}|rgba?\\([0-9.,\\s]{3,40}\\)|[a-zA-Z]{3,20})$");
  private static final Pattern WIDTH_STYLE = Pattern.compile("^(?:\\d{1,4}px|\\d{1,3}%|auto)$");
  private static final Pattern WHITE_SPACE = Pattern.compile("^(?:normal|nowrap|pre-wrap)$");

  public static String clean(String html) {
    if (html == null || html.isBlank()) return "";
    String once = Jsoup.clean(html, "https://sanitizer.invalid/", SAFE, new Document.OutputSettings().prettyPrint(false));
    Document doc = Jsoup.parseBodyFragment(once);
    doc.outputSettings(new Document.OutputSettings().prettyPrint(false));
    for (Element el : doc.select("[style]")) {
      String cleanStyle = sanitizeStyle(el.tagName().toLowerCase(Locale.ROOT), el.attr("style"));
      if (cleanStyle.isEmpty()) el.removeAttr("style");
      else el.attr("style", cleanStyle);
    }
    return doc.body().html();
  }

  private static String sanitizeStyle(String tag, String style) {
    if (style == null || style.isBlank()) return "";
    List<String> kept = new ArrayList<>();
    String[] parts = style.split(";");
    for (String part : parts) {
      int idx = part.indexOf(':');
      if (idx <= 0) continue;
      String prop = part.substring(0, idx).trim().toLowerCase(Locale.ROOT);
      String val = part.substring(idx + 1).trim();
      if (val.isEmpty() || val.length() > 140) continue;
      String low = val.toLowerCase(Locale.ROOT);
      if (low.contains("url") || low.contains("expression") || low.contains("javascript") || low.contains("vbscript") || low.contains("@import") || low.contains("data:")) continue;
      if (val.contains("{") || val.contains("}") || val.contains("<") || val.contains(">") || val.contains("\\") || val.contains("\"")) continue;
      boolean ok = switch (prop) {
        case "color", "background-color" -> COLOR_VAL.matcher(val).matches();
        case "border-color" -> COLOR_VAL.matcher(val).matches();
        case "font-family" -> FONT_FAMILY.matcher(val).matches();
        case "font-size" -> FONT_SIZE.matcher(val).matches() || low.matches("^(small|medium|large|x-small|x-large|xx-small|xx-large)$");
        case "font-weight" -> FONT_WEIGHT.matcher(val).matches();
        case "font-style" -> FONT_STYLE.matcher(val).matches();
        case "text-decoration", "text-decoration-line" -> TEXT_DECOR.matcher(low).matches();
        case "text-align" -> TEXT_ALIGN.matcher(low).matches();
        case "line-height" -> LINE_HEIGHT.matcher(val).matches();
        case "letter-spacing" -> LETTER_SPACING.matcher(val).matches();
        case "padding", "padding-top", "padding-bottom", "padding-left", "padding-right" -> NUM_PX.matcher(val).matches();
        case "margin", "margin-top", "margin-bottom" -> NUM_PX.matcher(val).matches();
        case "margin-left", "margin-right" -> NUM_PX.matcher(val).matches();
        case "border-radius" -> BORDER_RADIUS.matcher(val).matches();
        case "border-style" -> BORDER_STYLE.matcher(low).matches();
        case "border-width" -> BORDER_WIDTH.matcher(val).matches();
        case "border", "border-top", "border-bottom", "border-left", "border-right" -> BORDER_SHORTHAND.matcher(val).matches() || val.equalsIgnoreCase("none");
        case "white-space" -> WHITE_SPACE.matcher(low).matches();
        case "width" -> ("img".equals(tag) || "table".equals(tag) || "td".equals(tag) || "th".equals(tag)) && WIDTH_STYLE.matcher(val).matches();
        case "height" -> "img".equals(tag) && WIDTH_STYLE.matcher(val).matches();
        default -> false;
      };
      if (ok) kept.add(prop + ": " + val);
    }
    return String.join("; ", kept);
  }
}
