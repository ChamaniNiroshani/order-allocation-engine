-- Idempotent consumer (docs/adr/0014): one row per message whose database work is done. The row is inserted by the
-- SAME transaction as that work, so a redelivery hits the key and the work is not done twice.

CREATE TABLE processed_message (
    message_id   uuid         NOT NULL,
    event_type   varchar(64)  NOT NULL,
    processed_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT processed_message_pkey PRIMARY KEY (message_id)
);

-- The cleanup job: rows older than the retention.
CREATE INDEX idx_processed_message_processed_at ON processed_message (processed_at);
