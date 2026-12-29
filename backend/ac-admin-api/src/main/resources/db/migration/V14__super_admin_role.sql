-- 部署后若管理员用户名不是 admin，请执行一次：
-- INSERT INTO sys_user_role(user_id, role_id) SELECT u.id, r.id FROM sys_user u JOIN sys_role r ON r.code='SUPER_ADMIN' WHERE u.username='你的管理员用户名' ON CONFLICT DO NOTHING;
INSERT INTO sys_role(code, name, data_scope, builtin, remark) VALUES ('SUPER_ADMIN', '超级管理员', 'ALL', 1, '运营总负责人：拥有全部后台业务与审核权限（仍不含禁止类高危动作）') ON CONFLICT (code) DO NOTHING;
INSERT INTO sys_user_role(user_id, role_id)
SELECT u.id, r.id FROM sys_user u JOIN sys_role r ON r.code = 'SUPER_ADMIN'
WHERE u.username = 'admin' ON CONFLICT (user_id, role_id) DO NOTHING;
