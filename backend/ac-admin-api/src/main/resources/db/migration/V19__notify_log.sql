-- 通知邮件发送记录（测试发送与后续自动通知共用；用于排查与去重）
CREATE TABLE IF NOT EXISTS notify_send_log(
  id BIGSERIAL PRIMARY KEY,
  scene VARCHAR(32) NOT NULL, channel VARCHAR(16) NOT NULL DEFAULT 'EMAIL',
  target_mask VARCHAR(128) NOT NULL DEFAULT '', target_hash VARCHAR(64) NOT NULL DEFAULT '',
  activity_id BIGINT, biz_key VARCHAR(160) NOT NULL DEFAULT '',
  status VARCHAR(16) NOT NULL, error_msg VARCHAR(500) NOT NULL DEFAULT '',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_notify_log_created ON notify_send_log(created_at DESC);
