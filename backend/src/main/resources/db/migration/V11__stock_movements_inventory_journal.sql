-- V11: stock movements inventory journal and valuation snapshots (docs/use-cases.md 11, 4d, 12).

-- Products: add valuation snapshots and cost status
ALTER TABLE products ADD COLUMN IF NOT EXISTS average_cost numeric(18,6);
ALTER TABLE products ADD COLUMN IF NOT EXISTS inventory_value numeric(18,2);
ALTER TABLE products ADD COLUMN IF NOT EXISTS cost_status varchar(50) NOT NULL DEFAULT 'UNKNOWN';

-- Stock movements: add inventory journal and valuation columns
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS occurred_at timestamptz NOT NULL DEFAULT now();
UPDATE stock_movements SET occurred_at = date_created WHERE occurred_at IS NULL;

ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS reason varchar(255);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS unit_cost numeric(18,6);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS value_change numeric(18,2);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS inventory_value_before numeric(18,2);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS inventory_value_after numeric(18,2);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS average_cost_before numeric(18,6);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS average_cost_after numeric(18,6);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS cost_status varchar(50) NOT NULL DEFAULT 'UNKNOWN';
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS reversal_of_movement_id uuid REFERENCES stock_movements (id);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS user_id uuid REFERENCES users (id);
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS purchase_id uuid;
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS purchase_item_id uuid;
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS return_id uuid;
ALTER TABLE stock_movements ADD COLUMN IF NOT EXISTS return_item_id uuid;

CREATE INDEX IF NOT EXISTS idx_stock_movements_occurred_at ON stock_movements (occurred_at);
CREATE INDEX IF NOT EXISTS idx_stock_movements_reversal_of ON stock_movements (reversal_of_movement_id);
CREATE INDEX IF NOT EXISTS idx_stock_movements_user ON stock_movements (user_id);
CREATE INDEX IF NOT EXISTS idx_stock_movements_type ON stock_movements (type);

