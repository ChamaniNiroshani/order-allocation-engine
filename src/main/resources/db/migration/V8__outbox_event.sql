-- Transactional outbox (docs/adr/0013): an event is inserted by the SAME transaction that changes the order, and a
-- relay publishes it to RabbitMQ afterwards. published_at stays null until the broker has confirmed the message.

CREATE TABLE outbox_event (
    id              uuid                     NOT NULL,
    aggregate_type  varchar(64)              NOT NULL,
    aggregate_id    uuid                     NOT NULL,
    event_type      varchar(64)              NOT NULL,
    schema_version  integer                  NOT NULL,
    payload         jsonb                    NOT NULL,
    -- W3C trace context of the request that caused the event, so the trace continues across the broker
    traceparent     varchar(64),
    created_at      timestamptz              NOT NULL DEFAULT now(),
    published_at    timestamptz,
    attempts        integer                  NOT NULL DEFAULT 0,
    last_error      text,
    next_attempt_at timestamptz              NOT NULL DEFAULT now(),
    CONSTRAINT outbox_event_pkey PRIMARY KEY (id)
);

-- The relay: pending rows that are due, oldest first. Partial, so it stays small however long published rows are kept.
CREATE INDEX idx_outbox_event_pending ON outbox_event (created_at, next_attempt_at) WHERE published_at IS NULL;
-- The cleanup job: published rows older than the retention.
CREATE INDEX idx_outbox_event_published ON outbox_event (published_at) WHERE published_at IS NOT NULL;
