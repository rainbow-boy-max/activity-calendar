-- V6: 可配置的登录态有效期（C 端默认 24h，管理端默认 6h）
CREATE TABLE IF NOT EXISTS sys_auth_config(
  id INT PRIMARY KEY DEFAULT 1,
  c_ttl_seconds INT NOT NULL DEFAULT 86400,
  b_ttl_seconds INT NOT NULL DEFAULT 21600,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_by BIGINT,
  CONSTRAINT uq_single_auth_cfg CHECK (id = 1)
);
INSERT INTO sys_auth_config(id, c_ttl_seconds, b_ttl_seconds) VALUES (1, 86400, 21600) ON CONFLICT (id) DO NOTHING;
