-- GET /api/inventory lists the newest items first, so an item needs to know when it was created.
-- Items that already exist get the time of this migration; the item id breaks ties between them.

ALTER TABLE inventory_item ADD COLUMN created_at timestamp(6) with time zone NOT NULL DEFAULT now();

CREATE INDEX idx_inventory_item_created_at ON inventory_item (created_at DESC, item_id DESC);
