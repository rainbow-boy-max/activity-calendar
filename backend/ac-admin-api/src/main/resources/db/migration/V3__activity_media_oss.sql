ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS cover_url VARCHAR(500);
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS location VARCHAR(255);

CREATE TABLE IF NOT EXISTS sys_oss_config (
  id INT PRIMARY KEY DEFAULT 1,
  provider VARCHAR(16) NOT NULL DEFAULT 'LOCAL',
  endpoint VARCHAR(255),
  bucket VARCHAR(128),
  region VARCHAR(64),
  public_url VARCHAR(255),
  access_key_enc TEXT,
  secret_key_enc TEXT,
  enabled SMALLINT NOT NULL DEFAULT 0,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO sys_oss_config(id, provider, enabled) VALUES (1, 'LOCAL', 0) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS sys_media_item (
  id VARCHAR(36) PRIMARY KEY,
  local_flag SMALLINT NOT NULL DEFAULT 1,
  object_key VARCHAR(255) NOT NULL,
  mime VARCHAR(64) NOT NULL,
  size BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
