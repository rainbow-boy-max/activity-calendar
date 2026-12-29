-- V4: 独立表单库（1 表单可被多活动绑定，1 活动至多绑定 1 表单）+ 活动类型分类
CREATE TABLE IF NOT EXISTS form_lib(
  id BIGINT PRIMARY KEY,
  name VARCHAR(128) NOT NULL,
  schema JSONB NOT NULL,
  version INT NOT NULL DEFAULT 1,
  status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED',
  created_by BIGINT,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
ALTER TABLE act_activity ADD COLUMN IF NOT EXISTS category VARCHAR(32) NOT NULL DEFAULT '其他';

-- 迁移每个活动最新一版 frm_template 到 form_lib（沿用其 id，保证存量绑定无缝衔接）
INSERT INTO form_lib(id, name, schema, version, status, created_by, created_at)
SELECT t.id, a.title || ' - 报名表单', t.schema, t.version, 'PUBLISHED', t.created_by, t.created_at
FROM frm_template t
JOIN (SELECT activity_id, MAX(version) AS mv FROM frm_template GROUP BY activity_id) m
  ON m.activity_id = t.activity_id AND m.mv = t.version
JOIN act_activity a ON a.id = t.activity_id
ON CONFLICT (id) DO NOTHING;

-- 将 act_activity.form_template_id 统一指向 form_lib.id
UPDATE act_activity a SET form_template_id = t.id
FROM frm_template t
WHERE t.activity_id = a.id
  AND t.id = (SELECT id FROM frm_template WHERE activity_id = a.id ORDER BY version DESC LIMIT 1)
  AND EXISTS (SELECT 1 FROM form_lib fl WHERE fl.id = t.id);

-- 清理无法对应到表单库的悬空 form_template_id（避免查不到表单）
UPDATE act_activity a SET form_template_id = NULL WHERE a.form_template_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM form_lib fl WHERE fl.id = a.form_template_id);

-- 预置活动分类并写入已有 act_category 表
INSERT INTO act_category(name, sort)
SELECT v.name, v.sort FROM (VALUES
  ('文化沙龙', 1), ('户外运动', 2), ('课程培训', 3), ('行业峰会', 4),
  ('亲子活动', 5), ('公益志愿', 6), ('展览市集', 7), ('其他', 99)
) AS v(name, sort)
WHERE NOT EXISTS (SELECT 1 FROM act_category c WHERE c.name = v.name);

UPDATE act_activity SET category = '文化沙龙' WHERE title LIKE '%咖啡%' OR title LIKE '%读书会%' OR title LIKE '%工作坊%';
UPDATE act_activity SET category = '户外运动' WHERE title LIKE '%徒步%' OR title LIKE '%越野%' OR title LIKE '%登山%';
