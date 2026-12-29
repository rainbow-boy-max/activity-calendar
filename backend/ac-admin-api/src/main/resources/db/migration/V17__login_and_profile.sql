-- 登录方式拆分：密码登录 / 验证码登录各自独立开关（默认均开启）
ALTER TABLE notify_channel_cfg ADD COLUMN IF NOT EXISTS login_pwd_enabled BOOLEAN NOT NULL DEFAULT true;
ALTER TABLE notify_channel_cfg ADD COLUMN IF NOT EXISTS login_code_enabled BOOLEAN NOT NULL DEFAULT true;
-- 修复历史误配：登录验证码不再是密码登录的附加步骤；密码登录与验证码登录均为独立可选方式
UPDATE notify_channel_cfg SET login_need_code = false WHERE id = 1;
-- 个人中心昵称
ALTER TABLE c_user ADD COLUMN IF NOT EXISTS nickname VARCHAR(64) NOT NULL DEFAULT '';
