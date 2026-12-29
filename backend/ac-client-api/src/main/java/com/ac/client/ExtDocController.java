package com.ac.client;

import com.ac.common.ApiResponse;
import com.ac.common.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 外部文档链接阅读器：把语雀 / 飞书 / WPS / 腾讯文档 / 石墨 / Notion / Google 文档等
 * 公开文档的服务端可读正文提取为站内阅读视图（失败时前端可退回嵌入原网页或新窗口打开）。
 * 安全：仅允许 https + 文档平台域名白名单 + 公网 IP 校验 + 重定向上限 + 响应体 2MB 上限。
 */
@RestController
@RequestMapping("/api/c/ext-doc")
public class ExtDocController {
  private static final List<String> DOC_HOSTS = List.of(
      "yuque.com", "feishu.cn", "larksuite.com", "kdocs.cn", "wps.cn", "wps.com",
      "docs.qq.com", "shimo.im", "notion.so", "notion.site", "docs.google.com", "dingtalk.com");
  private static final int MAX_BYTES = 2 * 1024 * 1024;
  private static final int MAX_IMAGES = 40;
  private static final int MAX_OUT_HTML = 90000;
  private final HttpClient client = HttpClient.newBuilder()
      .connectTimeout(Duration.ofSeconds(6))
      .followRedirects(HttpClient.Redirect.NEVER)
      .build();
  private final ConcurrentHashMap<String, Deque<Long>> ipHits = new ConcurrentHashMap<>();

  @GetMapping("/read")
  public ApiResponse<Object> read(@RequestParam("url") String url, HttpServletRequest req) {
    String ip = req.getHeader("X-Real-IP") != null ? req.getHeader("X-Real-IP") : req.getRemoteAddr();
    if (rateLimited(ip == null ? "" : ip)) return ApiResponse.fail(ErrorCode.RATE_LIMIT.code, "文档读取过于频繁，请稍后再试");
    String cur;
    try { cur = normalizeAndCheck(url); }
    catch (IllegalArgumentException e) { return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage()); }
    String finalUrl = cur;
    HttpResponse<InputStream> resp = null;
    try {
      for (int hop = 0; hop <= 3; hop++) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(cur))
            .timeout(Duration.ofSeconds(11))
            .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36 AcReader/1.0")
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.5")
            .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.6")
            .GET().build();
        HttpResponse<InputStream> r = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        int code = r.statusCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
          if (r.body() != null) try { r.body().close(); } catch (Exception ignored) {}
          String loc = r.headers().firstValue("location").orElse("");
          if (loc.isEmpty()) throw new IllegalArgumentException("文档站点重定向缺少目标地址");
          String next = normalizeAndCheck(URI.create(cur).resolve(loc).toString());
          cur = next; finalUrl = next;
          if (hop == 3) throw new IllegalArgumentException("文档链接重定向次数过多");
          continue;
        }
        resp = r;
        if (code != 200) {
          if (r.body() != null) try { r.body().close(); } catch (Exception ignored) {}
          return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "文档站点返回 HTTP " + code + "（文档可能未公开、需要登录或链接已失效）");
        }
        break;
      }
      if (resp == null) return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "未能读取该文档链接");
      String ct = resp.headers().firstValue("content-type").orElse("").toLowerCase(Locale.ROOT);
      if (!ct.isEmpty() && !ct.contains("html") && !ct.contains("xml")) {
        try { resp.body().close(); } catch (Exception ignored) {}
        return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "该链接不是网页文档（Content-Type: " + ct + "）");
      }
      byte[] buf; boolean truncated = false;
      try (InputStream in = resp.body()) { buf = in.readNBytes(MAX_BYTES + 1); if (buf.length > MAX_BYTES) { truncated = true; buf = java.util.Arrays.copyOf(buf, MAX_BYTES); } }
      Document doc = Jsoup.parse(new ByteArrayInputStream(buf), null, finalUrl);
      String title = firstNonBlank(meta(doc, "property", "og:title"), meta(doc, "name", "twitter:title"), doc.title());
      String desc = firstNonBlank(meta(doc, "name", "description"), meta(doc, "property", "og:description"));
      doc.select("script, style, noscript, iframe, svg, canvas, nav, header, footer, aside, form, button").remove();
      Element root = pickRoot(doc);
      String[] htmlOut = new String[1];
      String readerHtml = buildReaderHtml(root, htmlOut);
      String text = root.text().trim();
      boolean extracted = text.length() >= 60 || readerHtml.contains("<img");
      if (readerHtml.length() > MAX_OUT_HTML) { readerHtml = readerHtml.substring(0, MAX_OUT_HTML) + "<p>……（内容较长，已截断，完整内容请点「新窗口打开」）</p>"; truncated = true; }
      String host = hostOf(finalUrl);
      Map<String,Object> m = new LinkedHashMap<>();
      m.put("url", url == null ? "" : url.trim());
      m.put("finalUrl", finalUrl);
      m.put("platform", platformOf(host));
      m.put("host", host);
      m.put("title", title.length() > 160 ? title.substring(0, 160) : title);
      m.put("description", desc.length() > 400 ? desc.substring(0, 400) : desc);
      m.put("contentHtml", extracted ? readerHtml : "");
      m.put("textLength", text.length());
      m.put("extracted", extracted);
      m.put("truncated", truncated);
      return ApiResponse.ok(m);
    } catch (IllegalArgumentException e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, e.getMessage());
    } catch (Exception e) {
      return ApiResponse.fail(ErrorCode.BAD_PARAM.code, "读取文档失败：目标站点无响应或拒绝访问，可尝试「嵌入原网页」或「新窗口打开」");
    }
  }

  private boolean rateLimited(String ip) {
    long now = System.currentTimeMillis();
    if (ipHits.size() > 5000) ipHits.clear();
    Deque<Long> d = ipHits.computeIfAbsent(ip, k -> new ArrayDeque<>());
    synchronized (d) {
      while (!d.isEmpty() && now - d.peekFirst() > 60000L) d.pollFirst();
      if (d.size() >= 30) return true;
      d.addLast(now); return false;
    }
  }

  private static String normalizeAndCheck(String raw) {
    if (raw == null || raw.isBlank()) throw new IllegalArgumentException("请填写文档链接");
    String s = raw.trim();
    URI u;
    try { u = new URI(s); } catch (Exception e) { throw new IllegalArgumentException("文档链接格式不正确"); }
    if (!"https".equalsIgnoreCase(u.getScheme())) throw new IllegalArgumentException("仅支持 https:// 开头的文档链接");
    if (u.getHost() == null) throw new IllegalArgumentException("文档链接缺少域名");
    if (u.getPort() != -1 && u.getPort() != 443) throw new IllegalArgumentException("文档链接不支持自定义端口");
    String host = u.getHost().toLowerCase(Locale.ROOT);
    if (!isDocHost(host)) throw new IllegalArgumentException("暂不支持自动提取该站点的正文（支持语雀、飞书、WPS、腾讯文档、石墨、Notion、Google 文档等），请改用嵌入或新窗口打开");
    if (!isPublicHost(host)) throw new IllegalArgumentException("文档域名解析到内网地址，已拒绝访问");
    if (u.getUserInfo() != null) throw new IllegalArgumentException("文档链接不支持携带账号信息");
    return u.toString();
  }

  private static boolean isDocHost(String host) {
    for (String d : DOC_HOSTS) if (host.equals(d) || host.endsWith("." + d)) return true;
    return false;
  }

  private static boolean isPublicHost(String host) {
    try {
      for (InetAddress a : InetAddress.getAllByName(host)) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return false;
        byte[] b = a.getAddress();
        if (b != null && b.length == 16 && (b[0] & 0xFE) == 0xFC) return false; // IPv6 ULA fc00::/7
      }
      return true;
    } catch (Exception e) { return false; }
  }

  private static String hostOf(String url) {
    try { String h = URI.create(url).getHost(); return h == null ? "" : h.toLowerCase(Locale.ROOT); } catch (Exception e) { return ""; }
  }

  static String platformOf(String host) {
    if (host.endsWith("yuque.com")) return "语雀";
    if (host.endsWith("feishu.cn") || host.endsWith("larksuite.com")) return "飞书";
    if (host.endsWith("kdocs.cn") || host.endsWith("wps.cn") || host.endsWith("wps.com")) return "WPS 文档";
    if (host.endsWith("docs.qq.com")) return "腾讯文档";
    if (host.endsWith("shimo.im")) return "石墨文档";
    if (host.endsWith("notion.so") || host.endsWith("notion.site")) return "Notion";
    if (host.endsWith("docs.google.com")) return "Google 文档";
    if (host.endsWith("dingtalk.com")) return "钉钉文档";
    return "外部文档";
  }

  private static String meta(Document doc, String attr, String val) {
    Element el = doc.selectFirst("meta[" + attr + "=" + val + "]");
    return el == null ? "" : el.attr("content").trim();
  }

  private static String firstNonBlank(String... vals) {
    for (String v : vals) if (v != null && !v.isBlank()) return v.trim();
    return "";
  }

  private static Element pickRoot(Document doc) {
    String[] sels = {"article", "main", "[role=main]", ".lake-content", ".ne-viewer", ".yuque-rich-text", ".markdown-body",
        ".doc-content", "#doc-content", ".ProseMirror", ".ql-editor", ".render-unit", ".content", "#content"};
    Element best = null; int bestLen = 0;
    for (String sel : sels) {
      for (Element c : doc.select(sel)) {
        int len = c.text().length();
        if (len > bestLen) { bestLen = len; best = c; }
      }
    }
    if (best == null || bestLen < 80) return doc.body() == null ? doc : doc.body();
    return best;
  }

  private static String buildReaderHtml(Element root, String[] outHolder) {
    if (root == null) { outHolder[0] = ""; return ""; }
    StringBuilder sb = new StringBuilder();
    Set<Element> blocks = Collections.newSetFromMap(new IdentityHashMap<>());
    Elements els = root.select("h1,h2,h3,h4,h5,h6,p,li,blockquote,pre,img");
    int[] imgs = {0};
    for (Element el : els) {
      String tag = el.normalName();
      if ("img".equals(tag)) {
        if (!isInsideAny(el, blocks)) addImg(sb, el, imgs);
        continue;
      }
      if (isInsideAny(el, blocks)) continue;
      blocks.add(el);
      String text = el.text().trim();
      if (!text.isEmpty()) {
        String esc = esc(text);
        switch (tag) {
          case "h1": case "h2": sb.append("<h2>").append(esc).append("</h2>"); break;
          case "h3": sb.append("<h3>").append(esc).append("</h3>"); break;
          case "h4": case "h5": case "h6": sb.append("<h4>").append(esc).append("</h4>"); break;
          case "li": sb.append("<p>• ").append(esc).append("</p>"); break;
          case "blockquote": sb.append("<blockquote>").append(esc).append("</blockquote>"); break;
          case "pre": sb.append("<pre>").append(esc).append("</pre>"); break;
          default: sb.append("<p>").append(esc).append("</p>");
        }
      }
      if (imgs[0] < MAX_IMAGES) for (Element im : el.select("img")) { if (imgs[0] >= MAX_IMAGES) break; addImg(sb, im, imgs); }
    }
    outHolder[0] = sb.toString();
    return outHolder[0];
  }

  private static boolean isInsideAny(Element el, Set<Element> blocks) {
    for (Element p = el.parent(); p != null; p = p.parent()) if (blocks.contains(p)) return true;
    return false;
  }

  private static void addImg(StringBuilder sb, Element im, int[] count) {
    if (count[0] >= MAX_IMAGES) return;
    String src = im.absUrl("src");
    if (src.isEmpty()) src = im.attr("src").trim();
    if (src.startsWith("//")) src = "https:" + src;
    if (!src.startsWith("https://")) return;
    if (src.length() > 1500) return;
    String alt = im.attr("alt");
    if (alt.length() > 120) alt = alt.substring(0, 120);
    sb.append("<p class=\"ext-doc-img\"><img src=\"").append(escAttr(src)).append("\" alt=\"").append(escAttr(alt)).append("\" loading=\"lazy\"></p>");
    count[0]++;
  }

  private static String esc(String s) {
    if (s == null) return "";
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }
  private static String escAttr(String s) { return esc(s).replace("'", "&#39;"); }
}
