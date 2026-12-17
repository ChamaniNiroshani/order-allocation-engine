# ADR-0014: Idempotent consumer with retry queues and a dead-letter queue

Date: 2026-12-16
Status: Accepted

## Context

[ADR-0013](0013-transactional-outbox.md) records durably that a refund may be owed, but nothing acted on it: the expiry
job called the gateway after its commit, so a crash or a failed call left a customer charged with no order and nothing
that remembered it ([#28](https://github.com/ChamaniNiroshani/order-allocation-engine/issues/28)). Something has to
consume the events. Delivery is at-least-once and unordered, so the consumer must cope with repeats, failures that pass,
and messages that can never succeed.

## Options considered

**Who refunds after an expiry**

1. **The job calls the gateway and the consumer does too.** Fastest refund, but two paths for one duty and two calls in
   the normal case.
2. **A `refund_request` table with its own retry job** (the first idea in #28). Works, but it is a second retry and
   alerting mechanism next to the outbox that now exists.
3. **Only the consumer of `ReservationExpired`.** One durable path; a refund waits for the relay and the broker.

**Where retries wait**

1. **Spring AMQP retry in the listener.** Little code, but the listener thread sleeps through the backoff, blocking the
   messages behind it, and the attempt count is lost on a restart.
2. **Retry queues with a TTL that dead-letter back.** The wait is in the broker: nothing blocks, and the count travels
   with the message. More queues, and the consumer has to publish the failed message itself.

## Decision

The consumer is the only one that refunds after an expiry (option 3), and it retries through TTL queues (option 2).

| Event | What the consumer does |
|---|---|
| `ReservationExpired` | refund by idempotency key, audit `REFUND_REQUESTED` |
| `LatePaymentReceived` (new) | refund by idempotency key, record "payment refunded" unless the saga already did |

- **A late payment** is still refunded by the saga at once, so the checkout answers as before. The event is written in
  the transaction that finds the payment late, so the refund also happens if the saga's call, or the app, fails.
- **A payment timeout** needs no event: if its refund call fails, the order stays `RESERVED`, expires, and gets one.
- **Deduplication:** `processed_message` (primary key `message_id`) is inserted in the same transaction as the database
  work. The gateway call comes first, with no transaction open and limited by `payment.timeout`. A crash between the
  call and the commit repeats both, which is safe because the gateway is idempotent on the key.
- **Manual acknowledgement**, after the commit.
- **Retries:** after 1 s, 10 s, 1 min and 5 min (`consumer.retry-delays`), one queue per delay
  (`oae.refunds.retry.<ms>ms`), because RabbitMQ only expires the head of a queue. Then `oae.events.dlq`.
- **Poison messages** (not JSON, unknown event type or schema version, unknown order, an order that is not expired or
  cancelled) go to `oae.events.dlq` at once.
- A failed message is published to its retry or dead-letter queue with a confirm **before** the original is
  acknowledged. If that publish fails, the original goes back to `oae.refunds`.

## Consequences

- **The gap of #28 is closed:** the expiry and the owed refund commit together, and the refund is retried until it
  succeeds or lands in a queue that raises an alert (`DeadLetterQueueNotEmpty`).
- **A refund is no longer immediate** after an expiry: it waits for the outbox poll (1 s, 30 s in `prod`).
- **Without a broker there are no refunds for expired orders**; they wait in the outbox. Before, one attempt was made
  directly. This matters for `render.yaml`, which provides no broker.
- **The gateway can be asked more than once:** by the saga and the consumer for a late payment, by two instances that get
  the same message at the same time, or after a crash. The idempotency key makes that one refund.
- **The dead-letter queue needs a person:** look, fix the cause, replay ([running.md](../running.md#dead-letter-queue)).
- `processed_message` rows are deleted after 30 days (`consumer.processed-retention`). A message replayed after that is
  processed again: one more gateway call that does nothing, and a second audit entry.
- **More queues to look after.** Changing a delay declares a new queue and leaves the old one, which drains by itself.
