-- Tax categories are a single global catalog shared by every store; products in any store link to
-- them through product_tax_categories. Any category that was owned by a store is promoted to
-- global (name and code are already globally unique) so existing product links keep working.
ALTER TABLE tax_categories DROP COLUMN IF EXISTS store_id;
