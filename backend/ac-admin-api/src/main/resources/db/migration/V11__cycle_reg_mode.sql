ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS cycle_reg_mode VARCHAR(16) NOT NULL DEFAULT 'UNIFIED';
COMMENT ON COLUMN act_activity.cycle_reg_mode IS 'UNIFIED=全周期统一报名窗口；PER_CYCLE=每期独立在当期开始前截止';
