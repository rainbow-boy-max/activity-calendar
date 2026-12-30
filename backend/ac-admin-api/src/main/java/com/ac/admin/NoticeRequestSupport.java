package com.ac.admin;
import com.ac.domain.NoticeMailService;
import jakarta.servlet.http.HttpServletRequest;

final class NoticeRequestSupport {
  private NoticeRequestSupport() {}
  static String baseUrl(NoticeMailService mail, HttpServletRequest req) { return mail.baseUrl(req == null ? null : req.getHeader("Origin"), req == null ? null : req.getHeader("Referer")); }
}
