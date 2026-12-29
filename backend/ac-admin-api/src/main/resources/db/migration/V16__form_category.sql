ALTER TABLE form_lib ADD COLUMN IF NOT EXISTS category_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_form_lib_cat ON form_lib(category_id);
COMMENT ON COLUMN form_lib.category_id IS '表单三级分类（act_category.scope=FORM）';
