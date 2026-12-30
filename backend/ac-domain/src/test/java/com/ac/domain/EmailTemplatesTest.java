package com.ac.domain;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class EmailTemplatesTest {
  @Test void allTenScenesHaveDefaultsAndSamples() {
    List<EmailTemplates.SceneDef> list = EmailTemplates.scenes();
    assertEquals(10, list.size());
    for (EmailTemplates.SceneDef s : list) {
      assertFalse(s.defaultSubject.isBlank());
      assertTrue(s.defaultBody.length() > 150, s.code);
      assertFalse(s.placeholders.isEmpty());
      Map<String,String> v = EmailTemplates.sampleVars(s.code);
      String card = EmailTemplates.buildEmailCard(s.code, s.defaultBody, v);
      assertTrue(card.contains("活动中心"), s.code);
      assertTrue(card.contains("<table"), s.code);
      assertTrue(card.contains("border-radius"), s.code);
      assertFalse(card.contains("{{"), "未替换占位符: " + s.code + " / " + card.substring(0, Math.min(200, card.length())));
    }
  }
  @Test void escapesUserVariablesAndStripsDangerousMarkup() {
    Map<String,String> v = EmailTemplates.sampleVars("REWARD");
    v.put("user_name", "<script>alert(1)</script>");
    v.put("reward_body", "<p onclick=\"alert(1)\">奖励</p><script>alert(2)</script><img src=\"javascript:alert(3)\">");
    String full = EmailTemplates.buildFullEmail("REWARD", "测试 {{user_name}}", EmailTemplates.defaultBody("REWARD"), v);
    assertFalse(full.contains("<script"), full);
    assertFalse(full.contains("onclick"), full);
    assertFalse(full.contains("javascript:"), full);
    assertTrue(full.contains("奖励"));
    assertTrue(full.contains("MIME") || full.contains("text/html") || full.contains("<html"));
  }
  @Test void subjectReplacesPlaceholders() {
    Map<String,String> v = new HashMap<>(); v.put("site_name", "活动中心"); v.put("activity_title", "春日咖啡");
    assertEquals("【活动中心】新活动上线：春日咖啡", EmailTemplates.renderSubject("【{{site_name}}】新活动上线：{{activity_title}}", v, "NEW_ACTIVITY"));
  }
}
