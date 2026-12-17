# ADR-0013: Transactional outbox, relayed to RabbitMQ

Date: 2026-12-16
Status: Accepted

## Context

Other parts of a system need to know what happened to an order, and after an expiry somebody has to make sure the refund
happens. Changing the database and then telling someone else is a **dual write**: the two cannot commit together. The
saga already has this gap ([#28](https://github.com/ChamaniNiroshani/order-allocation-engine/issues/28)): the expiry job
commits the expiry and then calls the gateway, so a crash or a failed call in between leaves a customer charged with no
order, and nothing that remembers the refund is owed.

## Options considered

1. **Publish directly after the commit.** Little code and no table. But a crash or a broker outage between the commit and
   the publish loses the event, and publishing *before* the commit can announce something that is then rolled back.
2. **Spring application events only** (`@TransactionalEventListener`). Decouples the code inside one process. The events
   live in memory: they are lost on a crash, and there is no retry. The same gap with another shape.
3. **Change data capture (Debezium).** Reads the changes from PostgreSQL's write-ahead log, so nothing polls and ordering
   follows commit order. It needs logical replication, a connector to run and monitor (usually with Kafka), and care with
   replication slots, which keep WAL while the connector is down. Too much machinery for one service.
4. **Transactional outbox with a polling relay.** The event is a row inserted in the same transaction as the state change;
   a relay publishes pending rows afterwards and retries. One table and one scheduled job, at the cost of polling.

## Decision

Option 4. `CheckoutSteps` and `ReservationExpiryService` write an `outbox_event` row in every transaction that changes a
checkout order, and `OutboxRelay` publishes the rows to RabbitMQ with publisher confirms.

| Event | When |
|---|---|
| `OrderReserved` | PENDING → RESERVED |
| `OrderFailed` | PENDING → FAILED (not enough stock) |
| `OrderPaid` | RESERVED → PAID |
| `OrderConfirmed` | PAID → CONFIRMED (by the saga or the recovery job) |
| `OrderCancelled` | RESERVED → CANCELLED (declined or timed out) |
| `ReservationExpired` | RESERVED → EXPIRED |
| `PaymentRefunded` | a late payment was given back (no status change) |

### The message

| | |
|---|---|
| Exchange | `oae.events`, a durable topic exchange |
| Routing key | the event type |
| `message-id` | the outbox row's id: consumers deduplicate on it |
| `content-type` | `application/json`, persistent delivery |
| Headers | `event-type`, `schema-version` (1), `traceparent` |
| Body | `orderId`, `itemId`, `quantity`, `status`, `occurredAt`, and `paymentId` / `reason` when there is one |

The idempotency key is not in the body: it is the caller's secret. The `traceparent` of the request is stored with the
row, and the relay publishes inside a span of that trace, so a consumer can continue it.

### The relay

Every `outbox.poll-interval` it claims a batch with `SELECT ... FOR UPDATE SKIP LOCKED`, so several instances never work on
the same row at the same time. A row is marked published only when the broker has confirmed it **and** has not returned it
as unroutable. Otherwise `attempts` goes up, the reason is kept in `last_error`, and the row waits 1 s, 2 s, 4 s and so on,
at most `outbox.max-backoff` (30 s). If there is no broker at all, one row per poll is tried and the rest stay due.

The claim's row locks are held while publishing. The saga never holds a lock across a remote call, but here nothing else
wants these rows (requests only insert), and the wait is bounded by `outbox.confirm-timeout`.

### The broker may be down

Requests only write to PostgreSQL, so checkouts keep working; events pile up and drain when the broker returns. RabbitMQ is
in no health group and `management.health.rabbit.enabled=false`, and nothing connects to it at startup.

## Consequences

- **A state change and its event are atomic.** Neither exists without the other.
- **Delivery is at-least-once, not exactly-once.** The broker and the database cannot commit together: if the application
  dies, or the confirm is lost, after RabbitMQ accepted a message and before the row is marked, the message is sent
  again. Consumers must be idempotent, using `message-id`.
- **No ordering guarantee.** A retried event is overtaken by later ones, and two instances publish in parallel. A consumer
  must not assume `OrderPaid` arrives before `OrderConfirmed`.
- **The table grows.** Published rows are deleted after `outbox.retention` (7 days). Pending rows are never deleted: with
  no broker for a long time the table only grows, and `outbox_pending` is the signal.
- **A topic exchange drops what no queue is bound for.** The durable queue `oae.events.inspect` is bound to `#`, so every
  event is routable and can be looked at. Nothing consumes it, so it keeps only the newest 1,000 messages (`outbox.inspection-queue.max-length`, overflow
  `drop-head`), each for at most 24 h. A queue added
  later receives only what is published after it was declared.
- **Polling** adds a query per second per instance, and up to one poll interval of latency.
- **Fixed later by [ADR-0014](0014-idempotent-consumer-and-dead-letter-queue.md): the refund gap of #28.** At the time of this decision, `ReservationExpired` now records durably that a refund may be owed, but
  nothing consumes it. The expiry job still calls `refund` directly and does not retry. The consumer, its idempotency and a
  dead-letter queue are the next step.
- The direct order and fulfilment flows publish no events.
