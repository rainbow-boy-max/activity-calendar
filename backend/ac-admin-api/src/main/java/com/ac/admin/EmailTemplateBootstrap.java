package com.ac.admin;
import com.ac.domain.EmailTemplates;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** 启动时补齐精美邮件模板（10 个场景）并把旧版 3 个验证码默认模板升级为新版设计 */
@Component
public class EmailTemplateBootstrap implements ApplicationRunner {
  private final JdbcTemplate db;
  public EmailTemplateBootstrap(JdbcTemplate db) { this.db = db; }
  @Override public void run(ApplicationArguments args) {
    try { EmailTemplates.ensureTemplates(db); } catch (Exception ignored) {}
  }
}
