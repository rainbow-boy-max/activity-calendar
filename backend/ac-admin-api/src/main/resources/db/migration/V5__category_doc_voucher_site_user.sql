-- V5: 三级分类 / 报名专属文档库 / 活动凭证 / C端用户与站点体系 / 站点专属活动
ALTER TABLE act_category ADD COLUMN IF NOT EXISTS status SMALLINT NOT NULL DEFAULT 1;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS category_id BIGINT;
UPDATE act_activity a SET category_id = c.id FROM act_category c WHERE a.category_id IS NULL AND a.category = c.name;
CREATE TABLE IF NOT EXISTS doc_lib(
  id BIGINT PRIMARY KEY, title VARCHAR(200) NOT NULL, content_html TEXT NOT NULL,
  version INT NOT NULL DEFAULT 1, created_by BIGINT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS act_doc_bind(
  activity_id BIGINT NOT NULL, doc_id BIGINT NOT NULL, sort INT NOT NULL DEFAULT 0,
  PRIMARY KEY (activity_id, doc_id)
);
CREATE OR REPLACE FUNCTION check_doc_bind_limit() RETURNS trigger AS $$
BEGIN
  IF (SELECT count(*) FROM act_doc_bind WHERE activity_id = NEW.activity_id) >= 5 THEN
    RAISE EXCEPTION 'one activity can bind at most 5 member documents';
  END IF;
  RETURN NEW;
END; $$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_doc_bind_limit ON act_doc_bind;
CREATE TRIGGER trg_doc_bind_limit BEFORE INSERT ON act_doc_bind FOR EACH ROW EXECUTE FUNCTION check_doc_bind_limit();
ALTER TABLE form_lib ADD COLUMN IF NOT EXISTS kind VARCHAR(16) NOT NULL DEFAULT 'REGISTER';
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS voucher_enabled SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS voucher_form_id BIGINT;
CREATE TABLE IF NOT EXISTS voucher_submission(
  id BIGINT PRIMARY KEY, activity_id BIGINT NOT NULL, registration_id BIGINT NOT NULL,
  data_enc TEXT NOT NULL, status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  review_note VARCHAR(500), reviewed_by BIGINT, reviewed_at TIMESTAMPTZ,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_voucher_reg UNIQUE(registration_id)
);
CREATE TABLE IF NOT EXISTS site_def(
  id BIGINT PRIMARY KEY, name VARCHAR(64) NOT NULL UNIQUE, site_url VARCHAR(255), guide_text VARCHAR(500),
  sort INT NOT NULL DEFAULT 0, status SMALLINT NOT NULL DEFAULT 1, created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS c_user(
  id BIGINT PRIMARY KEY, phone_enc TEXT, phone_bidx VARCHAR(64), email_enc TEXT, email_bidx VARCHAR(64),
  password_hash TEXT NOT NULL, extra_enc TEXT, status SMALLINT NOT NULL DEFAULT 1,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_cuser_phone_bidx ON c_user(phone_bidx) WHERE phone_bidx IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_cuser_email_bidx ON c_user(email_bidx) WHERE email_bidx IS NOT NULL;
CREATE TABLE IF NOT EXISTS c_user_site(
  id BIGSERIAL PRIMARY KEY, user_id BIGINT NOT NULL, site_id BIGINT NOT NULL, external_uid VARCHAR(128) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_cuser_site_pair UNIQUE(user_id, site_id),
  CONSTRAINT uq_cuser_site_uid UNIQUE(site_id, external_uid)
);
CREATE TABLE IF NOT EXISTS user_reg_form(
  id INT PRIMARY KEY DEFAULT 1, schema JSONB NOT NULL, version INT NOT NULL DEFAULT 1, updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_single_regform CHECK (id = 1)
);
INSERT INTO user_reg_form(id, schema, version) VALUES (1, '{"fields":[{"key":"nickname","label":"昵称","type":"text","required":false,"sensitiveLevel":"GENERAL"}]}'::jsonb, 1) ON CONFLICT (id) DO NOTHING;
INSERT INTO site_def(id, name, site_url, guide_text, sort) VALUES (900001, '官方社区站', '', '请先在官方社区站完成账号注册并获得站点用户 ID，然后回到本页继续填写。您可以联系管理员获取站点注册入口。', 1) ON CONFLICT (id) DO NOTHING;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS scope_type VARCHAR(16) NOT NULL DEFAULT 'PUBLIC';
CREATE TABLE IF NOT EXISTS act_site_bind(
  activity_id BIGINT NOT NULL, site_id BIGINT NOT NULL,
  PRIMARY KEY (activity_id, site_id)
);
