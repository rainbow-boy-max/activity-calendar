-- 活动奖励配置：是否在本系统发放奖励 / 虚拟或实物 / 奖励名称
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS reward_enabled SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS reward_type VARCHAR(16) NOT NULL DEFAULT 'VIRTUAL';
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS reward_name VARCHAR(128) NOT NULL DEFAULT '';
-- 实物奖励收件信息（敏感字段 SM4 加密，与报名记录一对一）
CREATE TABLE IF NOT EXISTS reg_shipping_info(
  id BIGSERIAL PRIMARY KEY,
  registration_id BIGINT NOT NULL UNIQUE,
  activity_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
  receiver_enc TEXT NOT NULL, phone_enc TEXT NOT NULL, phone_bidx VARCHAR(64),
  province VARCHAR(32) NOT NULL, city VARCHAR(32) NOT NULL, district VARCHAR(64) NOT NULL,
  detail_enc TEXT NOT NULL, postal_code VARCHAR(12) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_ship_activity ON reg_shipping_info(activity_id);
CREATE INDEX IF NOT EXISTS idx_ship_user ON reg_shipping_info(user_id);
-- 奖励发放记录（同一活动同一用户仅一条；虚拟奖励存模板与一人一码渲染结果；实物存收件与快递单号）
CREATE TABLE IF NOT EXISTS reward_grant(
  id BIGINT PRIMARY KEY,
  activity_id BIGINT NOT NULL, user_id BIGINT NOT NULL, registration_id BIGINT,
  source VARCHAR(24) NOT NULL DEFAULT 'REG_APPROVED',
  reward_type VARCHAR(16) NOT NULL DEFAULT 'VIRTUAL',
  reward_name VARCHAR(128) NOT NULL DEFAULT '',
  content_template TEXT, content_html TEXT, code VARCHAR(128),
  tracking_no VARCHAR(128) NOT NULL DEFAULT '',
  status VARCHAR(24) NOT NULL DEFAULT 'GRANTED',
  email_sent_at TIMESTAMPTZ, created_by BIGINT, shipped_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE(activity_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_reward_activity ON reward_grant(activity_id);
CREATE INDEX IF NOT EXISTS idx_reward_user ON reward_grant(user_id);
