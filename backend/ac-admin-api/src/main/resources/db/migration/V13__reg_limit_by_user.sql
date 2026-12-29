CREATE INDEX IF NOT EXISTS idx_reg_user_limit ON reg_registration(activity_id, user_id, cycle_key);
COMMENT ON COLUMN reg_registration.user_id IS '报名所属 C 端账号用户 ID，参与次数限制按此字段统计';
