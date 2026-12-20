# Order Allocation & Transaction Engine

**Allocates orders against limited stock under concurrent requests, without overselling, and without applying a retried
request twice.**

[![CI](https://github.com/ChamaniNiroshani/order-allocation-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/ChamaniNiroshani/order-allocation-engine/actions/workflows/ci.yml)
[![Quality gate](https://sonarcloud.io/api/project_badges/measure?project=ChamaniNiroshani_order-allocation-engine&metric=alert_status)](https://sonarcloud.io/dashboard?id=ChamaniNiroshani_order-allocation-engine)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=ChamaniNiroshani_order-allocation-engine&metric=coverage)](https://sonarcloud.io/dashboard?id=ChamaniNiroshani_order-allocation-engine)

All three locking strategies are tested with **twice as much ordered at once as is in stock, and none may oversell**
([test](src/test/java/com/chamani/order_allocation_engine/AbstractAllocationConcurrencyTest.java)). In a database
outage test, the slowest request went from **26.1 s to 3.1 s** after the fixes ([chaos report](docs/chaos.md)). All
numbers come from one loaded laptop: they compare designs, not capacity.

**639 tests** (unit and Testcontainers integration) run in CI, with **90.7% coverage** of the Java code, measured by
JaCoCo and checked by SonarCloud on every pull request ([code quality](docs/quality.md)).

## Demo

<!-- DEMO VIDEO: Chamani adds it here -->

**Run it locally in one command** (needs Docker): `docker compose --profile app up -d --build`
([URLs](#run-it-locally))

## The problem

The idea comes from FabFlow, a multi-tenant SaaS platform for CNC machining and fabrication: incoming orders compete for
limited machine capacity and material stock ([proposal](docs/PROPOSAL.md)). As soon as two requests arrive at once:

- a naive "check stock, then decrement" can **oversell**,
- a client that retries can be **served twice**,
- a multi-step allocation that fails halfway can leave **inconsistent data**.

## Why the naive approach fails

- **Check, then decrement.** Two requests read the same stock, both see enough, both take it.
- **Add only `@Version`.** The database now rejects the stale write, but the losing request simply fails, even if enough
  stock is left. Something has to retry it. (No measured result of this variant is recorded, so none is quoted.)
- **Add bounded retries.** Measured: on one hot item, with up to 5 attempts, **13.8% to 49.5% of requests still ended
  as 503**, depending on the number of users ([benchmarks](docs/benchmarks.md)).

## What I built

| Area | What it does |
|---|---|
| Locking | Three strategies behind one setting: `PESSIMISTIC` (default), `OPTIMISTIC`, `ATOMIC_UPDATE` |
| Idempotency | A key is bound to its request and to one endpoint; a unique constraint settles concurrent duplicates |
| Checkout saga | Reserve, charge with no lock held, confirm or compensate; a job expires stale reservations and requests a refund |
| Multi-warehouse | `NEAREST`, `FEFO` (first expiry, first out) or `SPLIT`; batch rows are locked in one fixed order so these locks cannot deadlock each other |
| Rate limiting | Per client IP, token buckets in Redis shared by all instances; 429 with `Retry-After`; fails open if Redis is down ([ADR-0012](docs/adr/0012-rate-limiting.md)) |
| Order events | Written in the same transaction as the state change, relayed to RabbitMQ with confirms and backoff; at-least-once ([ADR-0013](docs/adr/0013-transactional-outbox.md)) |
| Refunds from events | An idempotent consumer refunds expired and late payments, with retry queues and a dead-letter queue ([ADR-0014](docs/adr/0014-idempotent-consumer-and-dead-letter-queue.md)) |
| Operations | Metrics, JSON logs, tracing, SLOs and alerts, Docker image, CI that publishes the image |

API: `POST /api/orders`, `POST /api/checkout`, `POST /api/fulfilments`, documented in Swagger UI.

## Results

`POST /api/orders`, 10 to 200 concurrent users, 30 s runs, median of 3. Ranges are across the user counts.

| Mode | Hot item: successful orders/s | Hot item: ended as 503 | 100 items: requests/s |
|---|--:|--:|--:|
| **`PESSIMISTIC`** (default) | **94 to 102** | 0% | **438 to 471** |
| `OPTIMISTIC` | 63 to 70 | 13.8 to 49.5% | 295 to 412 |
| `ATOMIC_UPDATE` | 88 to 96 | 0% | 272 to 399 |

![Hot item: successful allocations per second against concurrent users](docs/img/hot-throughput.svg)

- I expected the single conditional `UPDATE` to win. **It did not**, so the row lock stayed the default
  ([ADR-0003](docs/adr/0003-default-locking-strategy.md)).
- **Read these as comparisons.** Measured on 2026-11-18 on a loaded laptop (i3-1305U, 7.7 GB) running the app, Postgres
  and k6 together, on Java 26 (the project targets 21). Some min-max ranges overlap. The saga, observability and
  per-endpoint key table were added later, and it was not re-measured.
- The stock checks held in all 72 runs, but stock was set so high that it **never ran out**: the benchmark measures
  speed, and the tests cover running out.
- Method, full tables and limits: [docs/benchmarks.md](docs/benchmarks.md).

## Architecture

```mermaid
flowchart LR
    Browser([Browser]) --> Console["Demo console<br/>React, via nginx"]
    Console --> RL
    Client([API client]) --> RL["Rate-limit filter"]
    RL <--> Redis[(Redis)]
    RL --> API[REST API]
    subgraph App["Spring Boot app"]
        RL
        API --> Orders["Orders<br/>facade + service"]
        API --> Saga["Checkout<br/>orchestrator"]
        API --> Fulfil["Fulfilment<br/>facade + service"]
        Orders --> Lock["Stock decrementer<br/>3 locking modes"]
        Fulfil --> Strategy["NEAREST / FEFO / SPLIT<br/>pure planning"]
        Expiry["Expiry job"]
        Relay["Outbox relay"]
        Consumer["Refund consumer"]
        Actuator["Actuator<br/>/actuator/prometheus"]
    end
    Saga --> Pay["Payment gateway<br/>fake, in memory"]
    DB --> Relay
    Relay --> MQ[(RabbitMQ)]
    MQ --> Consumer
    Consumer --> Pay
    Consumer --> DB
    Orders --> DB[(PostgreSQL)]
    Lock --> DB
    Saga --> DB
    Fulfil --> DB
    Expiry --> DB
    Prom[Prometheus] -- scrapes --> Actuator
    Grafana --> Prom
    App -- traces --> Jaeger
```

### Checkout saga

Each database step is its own short transaction. The payment call runs with **no transaction and no row lock open**.

```mermaid
sequenceDiagram
    participant C as Client
    participant O as Orchestrator
    participant DB as PostgreSQL
    participant P as Payment gateway
    C->>O: POST /api/checkout with Idempotency-Key
    O->>DB: tx: claim key, create order, reserve stock
    alt not enough stock
        O-->>C: 409, order FAILED
    else RESERVED
        O->>P: charge (no lock held, time limit)
        alt approved
            O->>DB: tx: RESERVED to PAID
            O->>DB: tx: PAID to CONFIRMED
            O-->>C: 201
        else declined
            O->>DB: tx: CANCELLED, release stock
            O-->>C: 402
        else timed out
            O->>P: refund by key
            O->>DB: tx: CANCELLED, release stock
            O-->>C: 502
        end
    end
    Note over O,DB: Expiry job: a stale RESERVED order is EXPIRED, its stock released and an event written, and its consumer requests the refund. A stale PAID order is CONFIRMED.
```

If the reservation expires while the payment is in flight, the late payment is refunded.

## Demo console

A React and TypeScript console (Vite, served by nginx at http://localhost:8088) drives the real API: it fires concurrent
orders and shows that **oversell stays at 0**, walks through the checkout saga, and compares the three warehouse
strategies.

![Concurrency page after a run: 200 orders against 100 units, 100 allocated, 100 rejected, oversell 0](docs/img/console-concurrency.png)

![Warehouses page after Compare strategies: NEAREST, FEFO and SPLIT plans for 60 units of MILK-1L](docs/img/console-warehouses.png)

## Observability

![Grafana dashboard with all 13 panels, after a k6 smoke run and a burst of rate-limited requests](docs/img/grafana-dashboard.png)

*The dashboard after a 45 s k6 smoke run (10 users, orders and checkouts) with rate limiting off, then a burst of
requests with a low limit to produce 429s. The dead-letter panel shows one old message left in the broker from earlier
testing, not from this run. The consumer panel is flat because nothing in this run needed a refund.*

The dashboard ([`allocation-engine.json`](observability/grafana/dashboards/allocation-engine.json)) has 13 panels:

| Group (two panels per line) | Panels |
|---|---|
| Requests, latency, errors | requests per second by outcome; latency p50, p95, p99; 5xx rate; lock retries |
| Saga | compensations by reason; active reservations |
| Connection pool and JVM | Hikari connections active and pending; heap used |
| Rate limiting | rejected and bypassed requests per second, per policy |
| Outbox | backlog; events published per second |
| Consumer | messages per second; dead-letter queue depth |

**SLOs** for orders and checkout, as targets and not measurements: p99 latency under 200 ms, and 99.9% of requests not
5xx. Three alerts: p99 latency above 200 ms, 5xx ratio above 0.1% (both for 5 minutes), and the dead-letter queue not
empty for 1 minute. Definitions: [docs/slo.md](docs/slo.md).

## Chaos engineering

![Grafana dashboard during the database outage test, after the fixes](docs/img/chaos-db-after.png)

*The dashboard during the database outage test (after the fixes): requests by outcome, latency, 5xx ratio and connection
pool. This is the older, smaller dashboard.*

PostgreSQL stopped for about 20 s under load (20 users, 60 s):

| | Before | After |
|---|---|---|
| Requests with no answer for 20 s or more | 20 | 0 |
| Slowest request | 26,052 ms | 3,135 ms |
| Server errors | 9 x 500 | 170 x 503 with `Retry-After`, no 500 |
| Readiness during the outage | never reported DOWN | DOWN in about 3 s |
| Stock invariant, orphan orders | held, none | held, none |

**The fix:** fail fast (3 s connection timeout) and answer "database unavailable" as a 503 with `Retry-After`. The
trade-off: requests that used to wait out this short outage are now rejected, so the client has to retry.

A second test **killed the app during checkouts**: after the restart, the expiry and recovery job left stock matching the
orders exactly. Both tests and their limits: [docs/chaos.md](docs/chaos.md).

## Decisions

Why it is built this way, including what was rejected: [architecture decision records](docs/adr/README.md).

## Known limitations

- **No hosted demo.** At 512 MB / 0.1 CPU a local simulation took about 7 minutes to start
  ([ADR-0010](docs/adr/0010-no-free-tier-hosting.md)).
- **Refunds for expired orders need RabbitMQ.** Without a broker they wait in the outbox, and a refund that keeps
  failing stays in the dead-letter queue until a person [replays it](docs/running.md#dead-letter-queue).
- **A checkout answered with an error may have saved something.** If the database is lost mid-saga, a reservation or
  payment record can stay until the expiry job picks it up (after 5 minutes by default).
- **All performance numbers come from one loaded laptop.** Compare them with each other only.
- **The client IP is only right behind zero or one proxy.** With the console in compose, requests reach the app through
  nginx, so the rate limiter counts the address of the nginx container unless `RATE_LIMIT_TRUST_FORWARDED_FOR=true`. Behind
  two proxies (for example a load balancer and nginx) the right-most `X-Forwarded-For` entry is the inner proxy, so its
  users would share one bucket. Not handled yet; no issue is open for it ([ADR-0012](docs/adr/0012-rate-limiting.md)).
- **No authentication**, and the payment gateway is a fake that forgets its charges on restart.
- **The image is large:** 672 MB in `docker images`, up from 556 MB when class data sharing was added for faster
  startup ([deploy notes](docs/deploy.md#startup-time-on-a-fraction-of-a-cpu)).

## What I would change at scale

None of these are built.

- **Shard hot SKUs:** split one item's stock over several rows, so orders stop queueing on a single lock.
- **Escrow or Redis counters:** hand out quantity from a fast counter and reconcile with the database.
- **Run several instances.** They would coordinate only through Postgres: row locks and a fixed batch lock order for
  stock, a primary key for idempotency keys, and `SKIP LOCKED` so two expiry jobs do not take the same order. That is
  the design, **not a tested result**: it has not been run with more than one instance, and the fake gateway would need
  to be replaced because each instance has its own memory.

## Run it locally

```bash
docker compose --profile app up -d --build
```

| What | URL |
|---|---|
| Demo console | http://localhost:8088 |
| App | http://localhost:8081 |
| Swagger UI | http://localhost:8081/swagger-ui.html |
| Grafana | http://localhost:3000/d/allocation-engine/allocation-engine |
| Jaeger | http://localhost:16686 |
| RabbitMQ management (`oae` / `oae-local`) | http://localhost:15672 |

**Rate limiting** (environment variables for the app):

| Variable | Default | Meaning |
|---|---|---|
| `RATE_LIMIT_ENABLED` | `true` | `false` switches it off (needed for load tests) |
| `RATE_LIMIT_DEMO_HEAVY_REQUESTS` / `RATE_LIMIT_DEMO_HEAVY_PERIOD` | `5` / `1m` | limit per IP on `POST /api/demo/concurrency-runs` |
| `RATE_LIMIT_DEMO_REQUESTS` / `RATE_LIMIT_DEMO_PERIOD` | `30` / `1m` | limit per IP on every other `/api/demo/**` |
| `RATE_LIMIT_API_REQUESTS` / `RATE_LIMIT_API_PERIOD` | `120` / `1m` | limit per IP on every other `/api/**` |
| `RATE_LIMIT_TRUST_FORWARDED_FOR` | `false` | `true` only behind one load balancer: count by the right-most `X-Forwarded-For` |
| `RATE_LIMIT_REDIS_TIMEOUT` | `500ms` | longest a request waits for Redis before it is let through |
| `SPRING_DATA_REDIS_HOST` / `SPRING_DATA_REDIS_PORT` | `localhost` / `6379` | where Redis is |

In the compose stack only `RATE_LIMIT_ENABLED` and the three `..._REQUESTS` variables are passed into the app
container.

**Order events** ([how to see them](docs/running.md#order-events-rabbitmq)):

| Variable | Default | Meaning |
|---|---|---|
| `OUTBOX_RELAY_ENABLED` | `true` | `false`: events are still written, this instance does not publish them |
| `OUTBOX_POLL_INTERVAL` / `OUTBOX_BATCH_SIZE` | `1s` / `100` | how often and how many |
| `OUTBOX_MAX_BACKOFF` | `30s` | longest wait between two attempts |
| `OUTBOX_RETENTION` | `7d` | how long published events are kept |
| `CONSUMER_ENABLED` | `true` | `false`: this instance does not consume, messages wait in `oae.refunds` |
| `CONSUMER_RETRY_DELAYS` | `1s,10s,1m,5m` | waits between redeliveries, then the dead-letter queue |
| `SPRING_RABBITMQ_HOST` / `_PORT` / `_USERNAME` / `_PASSWORD` | `localhost` / `5672` / `oae` / `oae-local` | the broker |

- **Put traffic on the dashboards** with k6 in Docker. Start the stack with the rate limit off first
  (PowerShell: `$env:RATE_LIMIT_ENABLED="false"; docker compose --profile app up -d`), then:
  `docker run --rm -i -v "${PWD}/load-tests:/scripts" -e BASE_URL=http://host.docker.internal:8081 -e VUS=10 -e DURATION=20s grafana/k6 run /scripts/smoke.js`
- **More:** [running from the IDE, logs, metrics and configuration](docs/running.md),
  [code quality and coverage](docs/quality.md).

## Testing

**Backend** (JDK 21 and Docker): `./mvnw verify`, or `.\mvnw.cmd verify` on Windows.

**End to end** (Node 22 and Docker): [Playwright](frontend/e2e/) drives Chromium against the running stack, with nothing
mocked: browser, nginx, backend, PostgreSQL ([ADR-0015](docs/adr/0015-playwright-end-to-end-tests.md)). CI runs it in its
own job.

```bash
docker compose --profile app up -d --build

cd frontend
npm ci
npx playwright install chromium    # first time only
npm run test:e2e                   # or: npm run test:e2e:ui
```

- **Wait about a minute between local runs.** One run of the suite uses 3 of the 5 concurrency runs allowed per minute
  (`demo-heavy`), so running it again at once can fail with a 429.
- **A local run changes your local data:** it deletes all fulfilment orders (the demo reset) and adds a few inventory
  items, with their orders.
- The console is expected at `http://localhost:8088`; set `E2E_BASE_URL` to test another address.
- After a failure, `npx playwright show-report` opens the report with screenshots and traces.

**Tech stack:** Java 21 · Spring Boot 3.5 · PostgreSQL 18 · Flyway · Testcontainers · Playwright · Micrometer · OpenTelemetry ·
Prometheus · Grafana · Jaeger · RabbitMQ · Redis · Bucket4j · React · TypeScript · Vite · k6 · springdoc · Docker ·
GitHub Actions · SonarCloud · JaCoCo
