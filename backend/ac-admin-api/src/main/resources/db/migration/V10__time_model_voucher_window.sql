ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS reg_start_at TIMESTAMPTZ;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS session_minutes INT;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS rest_minutes INT NOT NULL DEFAULT 0;
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS voucher_window VARCHAR(20) NOT NULL DEFAULT 'AFTER_REG';
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS voucher_need_approved SMALLINT NOT NULL DEFAULT 0;
-- 存量活动默认报名开始为空（即不限制报名开始），报名截止保持原 reg_end_at
COMMENT ON COLUMN act_activity.session_minutes IS '周期活动单场持续分钟数D；非周期为空';
COMMENT ON COLUMN act_activity.rest_minutes IS '周期活动场间休息分钟数R；周期步长L=D+R';
COMMENT ON COLUMN act_activity.voucher_window IS 'AFTER_REG=报名后至活动结束可交；ACTIVITY_TIME=仅正式活动时间窗口内可交';
