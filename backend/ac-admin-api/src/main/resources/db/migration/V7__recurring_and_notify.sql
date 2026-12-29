ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS recur_enabled SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS recur_interval INT NOT NULL DEFAULT 1;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS recur_unit VARCHAR(8) NOT NULL DEFAULT 'DAY';
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS auto_next SMALLINT NOT NULL DEFAULT 1;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS recur_until TIMESTAMPTZ;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS limit_enabled SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS limit_max INT NOT NULL DEFAULT 1;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS limit_scope VARCHAR(16) NOT NULL DEFAULT 'CYCLE';
ALTER TABLE reg_registration ADD COLUMN IF NOT EXISTS cycle_key VARCHAR(32) DEFAULT 'single';
CREATE INDEX IF NOT EXISTS idx_reg_limit_cnt ON reg_registration(activity_id, contact_phone_bidx, cycle_key);

CREATE TABLE IF NOT EXISTS notify_channel_cfg(
  id INT PRIMARY KEY DEFAULT 1,
  smtp_host VARCHAR(128) DEFAULT '', smtp_port INT NOT NULL DEFAULT 465, smtp_user VARCHAR(128) DEFAULT '',
  smtp_pass_enc TEXT, smtp_from_name VARCHAR(128) DEFAULT '', smtp_ssl BOOLEAN NOT NULL DEFAULT true, smtp_enabled BOOLEAN NOT NULL DEFAULT false,
  sms_ak_enc TEXT, sms_sk_enc TEXT, sms_sign_name VARCHAR(128) DEFAULT '', sms_region VARCHAR(32) DEFAULT 'cn-hangzhou', sms_enabled BOOLEAN NOT NULL DEFAULT false,
  mock_mode BOOLEAN NOT NULL DEFAULT true,
  email_channel_enabled BOOLEAN NOT NULL DEFAULT true, sms_channel_enabled BOOLEAN NOT NULL DEFAULT true,
  reg_need_code BOOLEAN NOT NULL DEFAULT false, login_need_code BOOLEAN NOT NULL DEFAULT false, reset_enabled BOOLEAN NOT NULL DEFAULT true,
  code_ttl_seconds INT NOT NULL DEFAULT 300, updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO notify_channel_cfg(id) VALUES (1) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS msg_template(
  id BIGSERIAL PRIMARY KEY, scene VARCHAR(32) NOT NULL, channel VARCHAR(16) NOT NULL,
  subject VARCHAR(200) DEFAULT '', content TEXT NOT NULL, sms_template_code VARCHAR(64) DEFAULT '', sms_param_key VARCHAR(32) DEFAULT 'code',
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(), CONSTRAINT uq_msg_scene_chan UNIQUE(scene, channel)
);
INSERT INTO msg_template(scene, channel, subject, content, sms_template_code, sms_param_key) VALUES
 ('REGISTER','EMAIL','【活动日历】注册验证码','<p>您好，您的注册验证码为：<b style="font-size:20px">{{code}}</b>，5 分钟内有效，请勿泄露给他人。如非本人操作请忽略。</p>','','code'),
 ('LOGIN','EMAIL','【活动日历】登录验证码','<p>您好，您的登录验证码为：<b style="font-size:20px">{{code}}</b>，5 分钟内有效。如非本人操作，请及时修改密码。</p>','','code'),
 ('RESET_PWD','EMAIL','【活动日历】密码重置验证码','<p>您好，您正在重置登录密码，验证码为：<b style="font-size:20px">{{code}}</b>，5 分钟内有效，请勿泄露。</p>','','code'),
 ('REGISTER','SMS','注册验证码','您的注册验证码为{{code}}，5分钟内有效，请勿泄露。','','code'),
 ('LOGIN','SMS','登录验证码','您的登录验证码为{{code}}，5分钟内有效，请勿泄露。','','code'),
 ('RESET_PWD','SMS','密码重置验证码','您的密码重置验证码为{{code}}，5分钟内有效，请勿泄露。','','code')
ON CONFLICT (scene, channel) DO NOTHING;

CREATE TABLE IF NOT EXISTS verify_code(
  id BIGSERIAL PRIMARY KEY, scene VARCHAR(32) NOT NULL, channel VARCHAR(16) NOT NULL,
  target_bidx VARCHAR(64) NOT NULL, code_hash VARCHAR(64) NOT NULL,
  exp_at TIMESTAMPTZ NOT NULL, used SMALLINT NOT NULL DEFAULT 0, fail_count INT NOT NULL DEFAULT 0,
  ip VARCHAR(64) DEFAULT '', created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_vc_target_scene ON verify_code(target_bidx, scene, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_vc_ip ON verify_code(ip, created_at DESC);