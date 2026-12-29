-- 网站信息（可在管理后台「网站信息」随时修改；全站 C 端与管理端品牌统一读取）
CREATE TABLE IF NOT EXISTS sys_site_info(
  id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
  site_name VARCHAR(64) NOT NULL DEFAULT '活动中心',
  logo_url VARCHAR(512) NOT NULL DEFAULT '',
  tagline VARCHAR(160) NOT NULL DEFAULT '发现值得参与的活动',
  footer_text VARCHAR(255) NOT NULL DEFAULT '',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO sys_site_info(id) VALUES (1) ON CONFLICT (id) DO NOTHING;
-- 客户端登录防爆破：按账号/按 IP 的失败窗口计数与临时锁定（DB 持久化，重启不丢）
CREATE TABLE IF NOT EXISTS sec_login_throttle(
  throttle_key VARCHAR(128) PRIMARY KEY,
  fail_count INT NOT NULL DEFAULT 0,
  window_start TIMESTAMPTZ NOT NULL DEFAULT now(),
  locked_until TIMESTAMPTZ,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_login_throttle_updated ON sec_login_throttle(updated_at);
