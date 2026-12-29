-- V9: 令牌版本与注销黑名单持久化到 PostgreSQL（后端容器更新/重启不再清空登录态）
CREATE TABLE IF NOT EXISTS sys_token_state(
  user_key VARCHAR(64) PRIMARY KEY,
  token_version BIGINT NOT NULL DEFAULT 1,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS sys_revoked_jti(
  jti VARCHAR(64) PRIMARY KEY,
  exp_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_revoked_jti_exp ON sys_revoked_jti(exp_at);
