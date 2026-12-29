-- V8: 活动分类与文档分类分域隔离（scope=ACTIVITY / DOC），文档库支持三级分类归纳
ALTER TABLE act_category ADD COLUMN IF NOT EXISTS scope VARCHAR(16) NOT NULL DEFAULT 'ACTIVITY';
ALTER TABLE doc_lib ADD COLUMN IF NOT EXISTS category_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_cat_scope ON act_category(scope, parent_id);
CREATE INDEX IF NOT EXISTS idx_doc_cat ON doc_lib(category_id);
UPDATE act_category SET scope = 'ACTIVITY' WHERE scope IS NULL OR scope = '';
