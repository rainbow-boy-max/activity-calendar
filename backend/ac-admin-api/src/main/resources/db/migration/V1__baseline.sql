-- ============================================================================
-- V1 基线：等保三级对齐的数据模型骨架（对应 docs/03-数据模型与接口契约.md）
-- 约定：敏感列后缀 _enc(密文) / _bidx(SM3 blind index) / _kv(密钥版本)
-- ============================================================================

CREATE TABLE IF NOT EXISTS sys_user(
  id BIGINT PRIMARY KEY, username VARCHAR(64) NOT NULL UNIQUE, display_name VARCHAR(64),
  password_hash VARCHAR(255) NOT NULL,
  status SMALLINT NOT NULL DEFAULT 1, pwd_updated_at TIMESTAMPTZ, pwd_history JSONB,
  failed_count INT NOT NULL DEFAULT 0, locked_until TIMESTAMPTZ,
  mfa_type VARCHAR(16), mfa_secret_enc TEXT, mfa_secret_bidx VARCHAR(32),
  last_login_at TIMESTAMPTZ, last_login_ip VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted SMALLINT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_role(
  id BIGSERIAL PRIMARY KEY, code VARCHAR(32) NOT NULL UNIQUE, name VARCHAR(64) NOT NULL,
  data_scope VARCHAR(16) NOT NULL DEFAULT 'SELF', builtin SMALLINT NOT NULL DEFAULT 1,
  remark VARCHAR(255), created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS sys_permission(
  id BIGSERIAL PRIMARY KEY, code VARCHAR(64) NOT NULL UNIQUE, name VARCHAR(64) NOT NULL,
  type VARCHAR(16) NOT NULL, parent_id BIGINT, path VARCHAR(128)
);
CREATE TABLE IF NOT EXISTS sys_user_role(user_id BIGINT NOT NULL, role_id BIGINT NOT NULL, PRIMARY KEY(user_id, role_id));
CREATE TABLE IF NOT EXISTS sys_role_permission(role_id BIGINT NOT NULL, permission_id BIGINT NOT NULL, PRIMARY KEY(role_id, permission_id));
CREATE TABLE IF NOT EXISTS sys_dict_type(id BIGSERIAL PRIMARY KEY, code VARCHAR(64) UNIQUE NOT NULL, name VARCHAR(64));
CREATE TABLE IF NOT EXISTS sys_dict_item(id BIGSERIAL PRIMARY KEY, type_code VARCHAR(64) NOT NULL, label VARCHAR(64), value VARCHAR(64), sort INT DEFAULT 0);

-- 三权分立种子：无单一超管账号
INSERT INTO sys_role(code, name, data_scope, remark) VALUES
  ('SYS_ADMIN','系统管理员','ALL','管用户与配置，不可查看审计'),
  ('SEC_ADMIN','安全管理员','ALL','管安全策略与密钥版本，不可改业务'),
  ('AUD_ADMIN','审计管理员','ALL','只读审计与日志，不可改任何业务'),
  ('ACT_EDITOR','活动编辑','SELF','活动与表单维护'),
  ('REG_REVIEWER','报名审核','SELF','报名审核与签到'),
  ('DATA_ANALYST','数据查看','SELF','只读统计与脱敏导出')
ON CONFLICT (code) DO NOTHING;

-- 审计链：分区 + 仅追加 + 行哈希串链
CREATE TABLE IF NOT EXISTS sec_audit_log(
  id BIGSERIAL, ts TIMESTAMPTZ NOT NULL DEFAULT now(),
  actor_id BIGINT, actor_role VARCHAR(32), action VARCHAR(64) NOT NULL,
  target_type VARCHAR(32), target_id VARCHAR(64), result SMALLINT NOT NULL DEFAULT 0,
  ip VARCHAR(64), trace_id VARCHAR(64), detail JSONB,
  prev_hash VARCHAR(64), row_hash VARCHAR(64) NOT NULL, key_ver INT NOT NULL DEFAULT 1,
  PRIMARY KEY (id, ts)
) PARTITION BY RANGE (ts);
CREATE TABLE IF NOT EXISTS sec_audit_log_default PARTITION OF sec_audit_log DEFAULT;
CREATE INDEX IF NOT EXISTS idx_audit_ts ON sec_audit_log(ts);
CREATE INDEX IF NOT EXISTS idx_audit_actor ON sec_audit_log(actor_id, ts);
CREATE INDEX IF NOT EXISTS idx_audit_action ON sec_audit_log(action, ts);

CREATE OR REPLACE FUNCTION forbid_audit_mutation() RETURNS trigger AS $body$
BEGIN
  RAISE EXCEPTION 'sec_audit_log is append-only: % not allowed', TG_OP;
END;
$body$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_audit_no_update ON sec_audit_log;
CREATE TRIGGER trg_audit_no_update BEFORE UPDATE OR DELETE ON sec_audit_log
FOR EACH ROW EXECUTE FUNCTION forbid_audit_mutation();

CREATE TABLE IF NOT EXISTS sec_login_log(
  id BIGSERIAL PRIMARY KEY, ts TIMESTAMPTZ NOT NULL DEFAULT now(), username VARCHAR(64),
  user_id BIGINT, factor1_ok SMALLINT, factor2_ok SMALLINT, result SMALLINT NOT NULL,
  ip VARCHAR(64), ua VARCHAR(255), fail_reason VARCHAR(64)
);
CREATE TABLE IF NOT EXISTS sec_token_deny(id BIGSERIAL PRIMARY KEY, jti VARCHAR(64) UNIQUE, user_id BIGINT, reason VARCHAR(64), exp TIMESTAMPTZ);
CREATE TABLE IF NOT EXISTS sec_sms_code(
  id BIGSERIAL PRIMARY KEY, phone_bidx VARCHAR(32) NOT NULL, code_hash VARCHAR(64) NOT NULL,
  scene VARCHAR(16), used SMALLINT NOT NULL DEFAULT 0, exp_at TIMESTAMPTZ NOT NULL,
  send_ip VARCHAR(64), attempt INT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS sec_blacklist(id BIGSERIAL PRIMARY KEY, type VARCHAR(16), value_bidx VARCHAR(64), reason VARCHAR(128), exp_at TIMESTAMPTZ);
CREATE TABLE IF NOT EXISTS crypto_key_wrap(
  id BIGSERIAL PRIMARY KEY, key_ver INT NOT NULL UNIQUE, purpose VARCHAR(32) NOT NULL,
  alg VARCHAR(16) NOT NULL DEFAULT 'SM4_GCM', wrapped_dek TEXT NOT NULL,
  kms_ref VARCHAR(128), status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), rotated_at TIMESTAMPTZ
);

CREATE TABLE IF NOT EXISTS act_category(id BIGSERIAL PRIMARY KEY, name VARCHAR(64) NOT NULL, parent_id BIGINT, sort INT DEFAULT 0);
CREATE TABLE IF NOT EXISTS act_activity(
  id BIGINT PRIMARY KEY, code VARCHAR(32) NOT NULL UNIQUE, title VARCHAR(128) NOT NULL,
  summary VARCHAR(255), cover_media_id BIGINT, content_html TEXT, content_digest VARCHAR(64),
  owner_user_id BIGINT, category_ids JSONB, tags JSONB,
  location_type VARCHAR(16), province VARCHAR(32), city VARCHAR(32),
  address_enc TEXT, address_bidx VARCHAR(32),
  reg_start_at TIMESTAMPTZ, reg_end_at TIMESTAMPTZ, start_at TIMESTAMPTZ, end_at TIMESTAMPTZ,
  quota_total INT NOT NULL DEFAULT 0, quota_used INT NOT NULL DEFAULT 0,
  waitlist_enabled SMALLINT NOT NULL DEFAULT 0, max_per_identity INT NOT NULL DEFAULT 1,
  allow_anonymous SMALLINT NOT NULL DEFAULT 1, edit_window VARCHAR(16) DEFAULT 'BEFORE_START',
  status VARCHAR(16) NOT NULL DEFAULT 'DRAFT', publish_at TIMESTAMPTZ, published_at TIMESTAMPTZ,
  form_template_id BIGINT, view_count INT NOT NULL DEFAULT 0, pinned SMALLINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT chk_quota CHECK (quota_used >= 0 AND quota_total >= 0)
);
CREATE TABLE IF NOT EXISTS act_activity_version(id BIGSERIAL PRIMARY KEY, activity_id BIGINT NOT NULL, snapshot JSONB NOT NULL, changed_by BIGINT, ts TIMESTAMPTZ NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS act_quota_ledger(id BIGSERIAL PRIMARY KEY, activity_id BIGINT NOT NULL, registration_id BIGINT, delta INT NOT NULL, kind VARCHAR(16) NOT NULL, ts TIMESTAMPTZ NOT NULL DEFAULT now());

CREATE TABLE IF NOT EXISTS frm_template(
  id BIGSERIAL PRIMARY KEY, activity_id BIGINT NOT NULL, version INT NOT NULL DEFAULT 1,
  schema JSONB NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'DRAFT', created_by BIGINT,
  published_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS reg_registration(
  id BIGINT PRIMARY KEY, activity_id BIGINT NOT NULL, template_id BIGINT, template_version INT,
  channel VARCHAR(16) NOT NULL, user_id BIGINT, retrieve_code_hash VARCHAR(64),
  contact_phone_enc TEXT, contact_phone_bidx VARCHAR(32),
  contact_name_enc TEXT, contact_name_bidx VARCHAR(32),
  id_card_enc TEXT, id_card_bidx VARCHAR(32), id_card_front6_bidx VARCHAR(32),
  id_card_verify VARCHAR(16) DEFAULT 'NONE',
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING', reject_reason VARCHAR(255),
  check_in_code VARCHAR(16), check_in_at TIMESTAMPTZ,
  submit_ip VARCHAR(64), submit_ua VARCHAR(255), version INT NOT NULL DEFAULT 0,
  order_id VARCHAR(64), amount NUMERIC(12,2), paid_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  deleted SMALLINT NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_reg_activity ON reg_registration(activity_id, status);
CREATE INDEX IF NOT EXISTS idx_reg_phone ON reg_registration(contact_phone_bidx);
CREATE INDEX IF NOT EXISTS idx_reg_idcard ON reg_registration(id_card_bidx);

CREATE TABLE IF NOT EXISTS reg_answer(
  id BIGSERIAL PRIMARY KEY, registration_id BIGINT NOT NULL, field_key VARCHAR(64) NOT NULL,
  value_kind VARCHAR(16) NOT NULL, value_plain TEXT, value_enc TEXT, value_bidx VARCHAR(32), value_kv INT,
  CONSTRAINT uq_answer UNIQUE(registration_id, field_key),
  CONSTRAINT chk_no_plain CHECK (value_plain IS NULL OR value_enc IS NULL)
);
CREATE TABLE IF NOT EXISTS reg_change_log(id BIGSERIAL PRIMARY KEY, registration_id BIGINT NOT NULL, field_key VARCHAR(64), before_masked TEXT, after_masked TEXT, actor BIGINT, ts TIMESTAMPTZ NOT NULL DEFAULT now(), reason VARCHAR(128));

CREATE TABLE IF NOT EXISTS media_object(
  id BIGINT PRIMARY KEY, provider VARCHAR(16) NOT NULL, bucket VARCHAR(64) NOT NULL,
  object_key VARCHAR(255) NOT NULL UNIQUE, asset_type VARCHAR(24) NOT NULL, class VARCHAR(8) NOT NULL,
  sensitive_level VARCHAR(16) NOT NULL DEFAULT 'GENERAL', enc_mode VARCHAR(16) NOT NULL DEFAULT 'NONE', kek_ref VARCHAR(64),
  mime VARCHAR(64), ext VARCHAR(16), size BIGINT, sha256 VARCHAR(64),
  width INT, height INT, duration_ms BIGINT, thumb_media_id BIGINT,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING', review_result VARCHAR(16), review_at TIMESTAMPTZ,
  activity_id BIGINT, registration_id BIGINT, uploaded_by BIGINT, uploaded_ip VARCHAR(64),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), purged_at TIMESTAMPTZ
);
CREATE TABLE IF NOT EXISTS media_ref(id BIGSERIAL PRIMARY KEY, media_id BIGINT NOT NULL, owner_type VARCHAR(16) NOT NULL, owner_id BIGINT, field_key VARCHAR(64), role VARCHAR(16));
CREATE TABLE IF NOT EXISTS media_sign_log(id BIGSERIAL PRIMARY KEY, media_id BIGINT NOT NULL, actor BIGINT, purpose VARCHAR(128), ip VARCHAR(64), ttl INT, ts TIMESTAMPTZ NOT NULL DEFAULT now());
