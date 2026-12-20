# Architecture decision records

New records start from [the template](0000-template.md).

| # | Title | Decision in one line |
|---|---|---|
| [0001](0001-partial-allocation-policy.md) | All-or-nothing allocation policy | An order gets the full quantity or nothing; a rejection is stored as `FAILED`. |
| [0002](0002-idempotency-key-scope.md) | Idempotency key scope | The key is bound to a hash of the request; reusing it with a different request is a 422. |
| [0003](0003-default-locking-strategy.md) | Default locking strategy | `PESSIMISTIC` is the default; the other two modes stay behind a setting. |
| [0004](0004-separate-multi-warehouse-fulfilment-flow.md) | Separate fulfilment flow | Warehouse and batch stock is a new flow, not a migration of `inventory_item`. |
| [0005](0005-lock-ordering.md) | Lock ordering | Batch rows are locked in ascending id order, so these locks cannot form a deadlock cycle. |
| [0006](0006-orchestrated-checkout-saga.md) | Orchestrated checkout saga | One orchestrator runs short transactions, with no lock held during payment, and compensates on failure. |
| [0007](0007-flyway-owns-the-schema.md) | Flyway owns the schema | Versioned SQL migrations change the schema; Hibernate only validates it. |
| [0008](0008-observability-stack.md) | Observability stack | Micrometer and OpenTelemetry feed Prometheus, Grafana and Jaeger. |
| [0009](0009-allocation-strategy-pattern.md) | Allocation strategy pattern | `NEAREST`, `FEFO` and `SPLIT` are pure functions behind one interface. |
| [0010](0010-no-free-tier-hosting.md) | No free-tier hosting | The demo is a recorded video; the project stays deployment-ready but is not hosted. |
| [0011](0011-demo-profile-and-server-side-concurrency-runs.md) | Demo profile, server-side runs | Demo features exist only with `demo.enabled`; the concurrency run happens inside the backend, because a browser cannot send requests at once. |
| [0012](0012-rate-limiting.md) | Rate limiting | Token buckets per client IP in Redis, shared by all instances; fails open. |
| [0013](0013-transactional-outbox.md) | Transactional outbox | Order events are written with the state change and relayed to RabbitMQ, at least once. |
| [0014](0014-idempotent-consumer-and-dead-letter-queue.md) | Idempotent consumer and dead-letter queue | Events are consumed once, retried through TTL queues, then dead-lettered. |
| [0015](0015-playwright-end-to-end-tests.md) | End-to-end tests with Playwright | A real browser drives the console against the whole running stack; nothing is mocked. |
