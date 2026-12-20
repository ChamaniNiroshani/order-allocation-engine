# How to run it

Everything needed to run, test and stop the project on your own machine. For what it is and why, see the
[README](../README.md).

- [Prerequisites](#prerequisites)
- [Quick start](#quick-start)
- [URLs](#urls)
- [Other ways to run it](#other-ways-to-run-it)
- [Tests](#tests)
- [Demo data](#demo-data)
- [Stopping](#stopping)
- [Troubleshooting](#troubleshooting)
- [Operating it](#operating-it): logs, metrics, rate limiting, order events, dead-letter queue

Run commands from the repository root unless a step says otherwise. Where Windows and macOS/Linux differ, both are
given; the Windows ones are PowerShell.

## Prerequisites

| Tool | Needed for | Notes |
|---|---|---|
| Git | getting the code | |
| Docker Desktop (or Docker Engine with the Compose plugin) | everything, tests included | must be running |
| JDK 21 or 25 | running the backend outside Docker, Java tests | CI and the Docker image use 21. Spring Boot 3.5 does not support JDK 26. |
| Node.js 22 | the dev server, frontend checks, end-to-end tests | the version CI and the frontend image use |

The quick start needs only Git and Docker: Java and Node run inside the image builds.

```bash
git clone https://github.com/ChamaniNiroshani/order-allocation-engine.git
cd order-allocation-engine
```

**Memory.** 8 GB of RAM is enough: the project is developed on a 7.7 GB laptop, where the running stack used about 1 GB
inside Docker when idle. Building the images and running the Java tests need much more than that.

On an 8 GB laptop:

- Close the browser tabs, IDEs and chat apps you do not need, especially during the first build and `verify`.
- Leave out the dashboards and tracing when you do not need them (see [what starts what](#what-starts-what)).
- On Windows, Docker Desktop with WSL 2 uses up to half of the RAM by default. To set the limit yourself, create
  `%UserProfile%\.wslconfig`, then run `wsl --shutdown` and start Docker Desktop again:

  ```ini
  [wsl2]
  memory=4GB
  swap=4GB
  ```

## Quick start

1. Start Docker Desktop.
2. Build and start the whole stack. The first run downloads images and dependencies, so it takes much longer than later
   ones.

   ```bash
   docker compose --profile app up -d --build --wait
   ```

3. Check that it is healthy. `--wait` returns once the health checks pass; to look again:

   ```bash
   docker compose --profile app ps
   curl http://localhost:8088/actuator/health/readiness
   ```

   In Windows PowerShell use `curl.exe` (plain `curl` is another command there). The answer is `{"status":"UP"}`.

4. Open the demo console at **http://localhost:8088**. The badge at the top right says `Backend: UP`.

No configuration is needed. To change database or broker settings, copy `.env.example` to `.env` (`cp` works in both
shells) and edit it. `.env` is gitignored: never commit real credentials.

The app in Docker runs with the **`demo` profile**, which lets any caller choose how stock is locked and how payments
end ([ADR-0011](adr/0011-demo-profile-and-server-side-concurrency-runs.md)). Never expose it publicly.

## URLs

For the Docker quick start:

| What | URL |
|---|---|
| Demo console | http://localhost:8088 |
| API | http://localhost:8081/api |
| Swagger UI | http://localhost:8081/swagger-ui.html (also on port 8088) |
| OpenAPI description | http://localhost:8081/v3/api-docs |
| Health | http://localhost:8081/actuator/health (`/readiness`, `/liveness`) |
| Prometheus | http://localhost:9090 |
| Grafana dashboard | http://localhost:3000/d/allocation-engine/allocation-engine |
| Jaeger | http://localhost:16686 |
| RabbitMQ management | http://localhost:15672 |

A backend started from Maven or the IDE is on port **8080** instead of 8081.

**Local only.** These are the defaults in `compose.yaml`, for your own machine. Never use them anywhere else.

| Service | User / password | Override in `.env` |
|---|---|---|
| RabbitMQ management | `oae` / `oae-local` | `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` |
| Grafana (only needed to edit; viewing needs no login) | `admin` / `admin` | `GRAFANA_ADMIN_PASSWORD` |
| PostgreSQL on `localhost:5433` | `postgres` / `postgres` | `DB_USERNAME`, `DB_PASSWORD`, `DB_PORT` |

## Other ways to run it

### What starts what

| Command | Starts |
|---|---|
| `docker compose up -d` | PostgreSQL, Redis, RabbitMQ, Prometheus, Grafana, Jaeger |
| `docker compose --profile app up -d --build` | all of the above, plus the app and the demo console |
| `docker compose up -d postgres redis rabbitmq` | only what the backend uses |
| `docker compose --profile app up -d --build app frontend` | the app, the console, PostgreSQL, Redis, RabbitMQ (what CI does) |

`app` is the only Compose profile. Prometheus, Grafana and Jaeger have none, so they start by default. Without Jaeger
the app works, but logs an error each time it cannot send traces.

### Backend from Maven or the IDE

Needs a JDK and Docker. If the app container is running, you can stop it to save memory:
`docker compose --profile app stop app frontend`.

Windows:

```powershell
$env:SPRING_PROFILES_ACTIVE = "demo"
.\mvnw.cmd spring-boot:run
```

macOS / Linux:

```bash
SPRING_PROFILES_ACTIVE=demo ./mvnw spring-boot:run
```

The API is on http://localhost:8080. Spring Boot's Docker Compose support starts the services that have no profile and
connects to them. In an IDE, run `OrderAllocationEngineApplication` with the same environment variable.

To start only some services yourself, switch that support off with `SPRING_DOCKER_COMPOSE_ENABLED=false`. The app then
uses the defaults (PostgreSQL on 5433, Redis on 6379, RabbitMQ on 5672) and does **not** read `.env`: if you changed
the database settings, set `DB_URL`, `DB_USERNAME` and `DB_PASSWORD` in the same shell.

| Spring profile | Effect |
|---|---|
| `demo` | the demo endpoints the console needs, and the demo warehouses and batches |
| `dev` | print every SQL statement, and load the demo warehouses and batches |
| `json` | one JSON object per log line |
| `prod` | for a deployed instance: see [deploy.md](deploy.md#what-the-prod-profile-changes) |

Without a profile the app runs, but the console's Concurrency and Warehouses pages say the demo features are off.

### Frontend dev server (hot reload)

Start a backend with the `demo` profile (above), then in a second terminal:

```bash
cd frontend
npm ci         # first time, and after package-lock.json changes
npm run dev    # http://localhost:5173
```

The dev server forwards `/api`, `/actuator`, Swagger UI and `/v3/api-docs` to `http://localhost:8080`. To use the app
running in Docker instead:

```powershell
$env:BACKEND_URL = "http://localhost:8081"; npm run dev        # Windows
```

```bash
BACKEND_URL=http://localhost:8081 npm run dev                  # macOS / Linux
```

More about the console: [`frontend/README.md`](../frontend/README.md).

### Try the fulfilment strategies from a script

With the backend from Maven on port 8080 (`demo` or `dev` profile),
[`demo-fulfilment.ps1`](demo-fulfilment.ps1) sends the same order with `NEAREST`, `FEFO` and `SPLIT` and prints which
batches each one used (Windows):

```powershell
powershell -ExecutionPolicy Bypass -File docs\demo-fulfilment.ps1
```

For the Docker app add `-BaseUrl http://localhost:8081`.

## Tests

### Backend

Docker must be running: the integration tests start their own PostgreSQL, Redis and RabbitMQ with Testcontainers. The
Compose stack is not needed, and stopping it saves memory.

| | Windows | macOS / Linux |
|---|---|---|
| All tests | `.\mvnw.cmd test` | `./mvnw test` |
| All tests, the jar and the coverage report | `.\mvnw.cmd verify` | `./mvnw verify` |

The JaCoCo coverage report is at `target/site/jacoco/index.html` after `verify`. SonarCloud and the quality gate:
[quality.md](quality.md).

### Frontend checks

In `frontend/`, after `npm ci`:

```bash
npm run lint             # oxlint
npx tsc -b               # type-check the console
npm run typecheck:e2e    # type-check the end-to-end tests
npm run build            # type-check, then build into dist/
```

The console has no unit tests; it is covered by the end-to-end tests.

### End-to-end tests (Playwright)

They drive Chromium against the **running** stack, so do the [quick start](#quick-start) first. Then, in `frontend/`:

```bash
npm ci
npx playwright install chromium    # first time only (on Linux add --with-deps)
npm run test:e2e                   # headless
npm run test:e2e:ui                # UI mode: pick tests and watch them
```

- **Run one suite at a time, and wait about a minute before the next.** A run uses 3 of the 5 concurrency runs allowed
  per minute.
- **A run changes your local data:** it deletes all fulfilment orders and adds a few inventory items, with their orders.
- To test another address, set `E2E_BASE_URL` (default `http://localhost:8088`).
- After a failure, `npx playwright show-report` shows screenshots and traces.

Why Playwright, and why nothing is mocked: [ADR-0015](adr/0015-playwright-end-to-end-tests.md).

### Load tests, benchmarks and chaos experiments

| Script | What it does | Details |
|---|---|---|
| `load-tests/smoke.js` | a little traffic on both order flows, to fill the dashboards | below |
| `load-tests/hot-item.js`, `spread.js` | k6 load on one item, or spread over many | [load-tests/README.md](../load-tests/README.md) |
| `load-tests/run-matrix.ps1`, `summarize.ps1`, `make-report.ps1` | the benchmark matrix and its report | [benchmarks.md](benchmarks.md) |
| `load-tests/chaos-db.ps1`, `chaos-app.ps1`, `chaos-summary.ps1` | stop PostgreSQL or kill the app under load | [chaos.md](chaos.md) |
| `docs/smoke-live.ps1` | smoke test of a deployed instance (creates a little data) | [deploy.md](deploy.md) |

**`run-matrix.ps1` empties the `inventory_item`, `orders` and `allocation` tables of your local database.** The chaos
scripts stop containers on purpose. Read the linked page before running either. The `.ps1` scripts are written for
Windows PowerShell.

k6 runs in Docker, so there is nothing to install. It sends everything from one address, so switch rate limiting off
for the run. Windows:

```powershell
$env:RATE_LIMIT_ENABLED = "false"
docker compose --profile app up -d --wait
docker run --rm -i -v "${PWD}/load-tests:/scripts" -e BASE_URL=http://host.docker.internal:8081 -e VUS=10 -e DURATION=20s grafana/k6 run /scripts/smoke.js
Remove-Item Env:RATE_LIMIT_ENABLED
docker compose --profile app up -d --wait
```

macOS / Linux (`--add-host` is needed on Linux):

```bash
RATE_LIMIT_ENABLED=false docker compose --profile app up -d --wait
docker run --rm -i --add-host=host.docker.internal:host-gateway -v "$PWD/load-tests:/scripts" -e BASE_URL=http://host.docker.internal:8081 -e VUS=10 -e DURATION=20s grafana/k6 run /scripts/smoke.js
docker compose --profile app up -d --wait
```

## Demo data

The demo warehouses and batches are loaded at startup by the `demo` and `dev` profiles. To put them back, press
**Reset demo data** on the Warehouses page, or call the endpoint (`demo` profile only; use port 8081 or 8080 to reach
the app directly):

```powershell
Invoke-RestMethod -Method Post http://localhost:8088/api/demo/reset    # Windows
```

```bash
curl -X POST http://localhost:8088/api/demo/reset                      # macOS / Linux
```

It restores warehouses and batches, with expiry dates counted from today, and **deletes all fulfilment orders**.
Inventory items and direct or checkout orders stay. The only way to clear everything is to delete the database volume
([below](#stopping)).

## Stopping

```bash
docker compose --profile app down
```

This removes the containers and **keeps your data** (the named volumes for PostgreSQL, RabbitMQ, Prometheus and
Grafana). Traces in Jaeger and rate-limit counts in Redis are not kept. Include `--profile app`, or the app and console
containers are left behind. To stop without removing: `docker compose --profile app stop`.

> **Warning: `docker compose --profile app down -v` also deletes the volumes. All orders, stock, queued messages,
> metrics and dashboard changes are gone for good.** Use it only when you want to start from an empty database.

## Troubleshooting

| Symptom | What to do |
|---|---|
| `Cannot connect to the Docker daemon`, or an error mentioning `dockerDesktopLinuxEngine` | Docker is not running. Start Docker Desktop and wait until it says it is running. Testcontainers tests fail for the same reason. |
| `port is already allocated`, or `bind: ... already in use` | Something else holds the port. Find it (below), stop it, or move the port in `.env`. |
| `429 Too Many Requests`, or "try again in N s" in the console | [Rate limiting](#rate-limiting). Wait the seconds in `Retry-After`: 5 concurrency runs, 30 other demo calls and 120 other API calls per minute. Behind the console, everyone shares one limit. |
| An E2E run fails on the concurrency test with 429 | Two runs overlapped, or followed too closely. Wait a minute and run one. |
| E2E tests fail with `ERR_CONNECTION_REFUSED` | The stack is not up. Do the [quick start](#quick-start) first. |
| Build or containers are killed, restart repeatedly, or everything is very slow | Out of memory. Close other apps, start only what you need ([what starts what](#what-starts-what)), and check the WSL limit ([prerequisites](#prerequisites)). `docker stats` shows who uses what; `docker compose --profile app logs app` shows why the app stopped. |
| The concurrency E2E test is slow or times out on a busy machine | Right after a start the app is slower. It has taken from about 20 s to about 100 s on the same laptop. Close other apps and run again. |
| `release version 21 not supported` from Maven | Maven is using an older JDK. `./mvnw -v` shows which; point `JAVA_HOME` at JDK 21 or 25. |
| The console shows `Backend: DOWN` | `docker compose --profile app ps`, then `docker compose --profile app logs app`. With the dev server, check `BACKEND_URL`. |

**Who holds a port?**

```powershell
Get-NetTCPConnection -LocalPort 8088 -State Listen | ForEach-Object { Get-Process -Id $_.OwningProcess }   # Windows
```

```bash
lsof -i :8088                                                                                             # macOS / Linux
```

If the process is Docker itself (`com.docker.backend`, `wslrelay`), another container holds the port: `docker ps` shows
which.

Ports you can move in `.env`: `APP_PORT` (8081), `FRONTEND_PORT` (8088), `DB_PORT` (5433), `REDIS_PORT` (6379),
`RABBITMQ_PORT` (5672), `RABBITMQ_MANAGEMENT_PORT` (15672). If you move `FRONTEND_PORT`, set `E2E_BASE_URL` to match.
A backend run from Maven does not read `.env` for these unless Spring Boot's Docker Compose support is on. Ports 3000,
9090, 16686, 4318 and the app's own 8080 are fixed in the files.

## Operating it

### Logs

Locally the logs are readable text; every line carries `req=<request id>` (the `X-Request-Id` header, or a generated
one, returned in the response), `trace=<trace id>` (the same id Jaeger shows) and, inside an order, `order=<order id>`.
SQL is not logged by default.

For JSON logs use the `json` or `prod` [Spring profile](#backend-from-maven-or-the-ide): one object per line (Elastic Common Schema),
with `requestId`, `orderId`, `traceId`, `spanId` and the business event fields.

### Metrics, dashboards and traces

`docker compose up -d` also starts Prometheus, Grafana and Jaeger (images pinned in `compose.yaml`).

| What | URL |
|---|---|
| Grafana dashboard "Allocation Engine" (no login to view) | http://localhost:3000/d/allocation-engine/allocation-engine |
| Prometheus (targets: Status > Targets) | http://localhost:9090 |
| Raw metrics the app exposes | `/actuator/prometheus` on the app's port (8080 or 8081) |
| Jaeger, traces (service `order-allocation-engine`) | http://localhost:16686 |

Every request is traced (HTTP, then each saga step, the payment gateway call and the SQL under it) and sent to Jaeger
over OTLP, sampling 100% locally (`management.tracing.sampling.probability`). Without Jaeger running the app still works,
but the exporter logs an ERROR ("Failed to export spans") each time it tries to send a batch. Tracing is off in the
tests and in `load-tests/run-matrix.ps1`.

The Grafana admin password is `GRAFANA_ADMIN_PASSWORD` (default `admin`, for local use only).

The "Rate limit: rejected and bypassed/s per policy" panel shows requests answered 429 (`rejected`) and requests let
through because Redis did not answer (`bypassed`), from `rate_limit_requests_total{policy,outcome}`. `bypassed` should
stay at zero: above it, nothing is being limited.

### Rate limiting

`/api/**` is limited per client IP, `/api/demo/**` more strictly and a concurrency run most strictly; settings are in the [README](../README.md#configuration)
and the reasons in [ADR-0012](adr/0012-rate-limiting.md). The buckets are in Redis: `docker compose up -d` starts it on
`127.0.0.1:6379`, and without it the app runs unlimited. To empty all buckets: `docker exec oae-redis redis-cli flushall`.

### Order events (RabbitMQ)

Every change of a checkout order writes an event to the `outbox_event` table, and the relay publishes it to the topic
exchange `oae.events` ([ADR-0013](adr/0013-transactional-outbox.md)). `docker compose up -d` starts the broker.

**See the messages:** open **http://localhost:15672** (user `oae`, password `oae-local`, or `RABBITMQ_USERNAME` /
`RABBITMQ_PASSWORD` from `.env`), then Queues and Streams > `oae.events.inspect` > Get messages. Set "Ack Mode" to
"Nack message requeue true" to leave them in the queue. Each shows its routing key, `message_id`, headers and JSON body.
To receive only some events, bind your own queue to `oae.events` with a key such as `OrderConfirmed` or `#`.

Nothing consumes that queue, so it keeps only the newest 1,000 messages (`outbox.inspection-queue.max-length`), each for
at most 24 h; the oldest is dropped first.

**After changing the queue's limits** (also: a queue created before the limit was 1,000): RabbitMQ does not change the
arguments of an existing queue. The application still starts and publishes, but the queue keeps its old limit and the log
shows `PRECONDITION_FAILED - inequivalent arg 'x-max-length'`. Delete the queue once, which discards its messages, then
restart the application, which declares it again:

```bash
docker exec oae-rabbitmq rabbitmqctl delete_queue oae.events.inspect
docker compose --profile app restart app
```

(Or delete it in the management UI: Queues and Streams > `oae.events.inspect` > Delete. Running from the IDE, restart that
run instead.) Between the delete and the restart no queue is bound, so new events stay pending and are sent afterwards.

**See what is waiting:**

```bash
docker exec oae-postgres psql -U postgres -d order_allocation_database -c "SELECT event_type, attempts, next_attempt_at, left(last_error, 60) FROM outbox_event WHERE published_at IS NULL ORDER BY created_at"
```

Grafana's "Outbox backlog" and "Outbox publishing/s" panels show `outbox_pending`, `outbox_oldest_pending_age_seconds`,
`outbox_published_total` and `outbox_publish_failures_total`.

**Try an outage:** `docker compose stop rabbitmq`, place some orders (they succeed), watch the backlog grow, then
`docker compose start rabbitmq`. It drains within `outbox.max-backoff` (30 s) of the broker being ready.

### The consumer: refunds from events

The application consumes `ReservationExpired` and `LatePaymentReceived` from the queue `oae.refunds` and refunds the
payment by idempotency key ([ADR-0014](adr/0014-idempotent-consumer-and-dead-letter-queue.md)). A failed message is
retried after 1 s, 10 s, 1 min and 5 min, then moved to `oae.events.dlq`. With the consumer stopped
(`CONSUMER_ENABLED=false`) or RabbitMQ down, nothing is lost: messages wait.

#### See it work (Windows `cmd`)

This makes a reservation expire while its payment is still running, which produces both events. Start the stack with a
slow gateway and a short reservation time:

```bat
set PAYMENT_FAKE_LATENCY_MS=8000
set CHECKOUT_RESERVATION_TTL=2s
set CHECKOUT_EXPIRY_INTERVAL=1s
docker compose --profile app up -d --build --wait
```

**An event consumed.** Create an item, put its `itemId` into `ITEM`, and check out:

```bat
curl -s -X POST http://localhost:8081/api/inventory -H "Content-Type: application/json" -d "{\"quantityAvailable\":10}"
set ITEM=paste-the-itemId-here
curl -s -X POST http://localhost:8081/api/checkout -H "Content-Type: application/json" -H "Idempotency-Key: demo-1" -d "{\"itemId\":\"%ITEM%\",\"quantityRequested\":1}"
docker exec oae-postgres psql -U postgres -d order_allocation_database -c "SELECT p.event_type, p.processed_at, e.aggregate_id AS order_id FROM processed_message p JOIN outbox_event e ON e.id = p.message_id ORDER BY p.processed_at DESC LIMIT 5"
```

The checkout answers `EXPIRED` with "payment refunded", and the query shows `ReservationExpired` and
`LatePaymentReceived`. Use a new `Idempotency-Key` each time you repeat it. (If your `.env` sets `DB_USERNAME` or `DB_NAME`, use those in the `psql` commands.)

**A duplicate skipped.** Make the relay publish the last expiry again, with the same message id:

```bat
docker exec oae-postgres psql -U postgres -d order_allocation_database -c "UPDATE outbox_event SET published_at = NULL WHERE id = (SELECT id FROM outbox_event WHERE event_type = 'ReservationExpired' ORDER BY created_at DESC LIMIT 1)"
curl -s http://localhost:8081/actuator/metrics/consumer.messages.duplicates
```

**A message in the dead-letter queue.** Write an event with an empty body, which can never be processed:

```bat
docker exec oae-postgres psql -U postgres -d order_allocation_database -c "INSERT INTO outbox_event (id, aggregate_type, aggregate_id, event_type, schema_version, payload) VALUES (gen_random_uuid(), 'Order', gen_random_uuid(), 'ReservationExpired', 1, '{}')"
docker exec oae-rabbitmq rabbitmqctl list_queues name messages
```

Give the relay a few seconds. To go back to the normal settings, close the window, or clear the three variables and run
`docker compose --profile app up -d` again.

#### Dead-letter queue

**Alert:** Prometheus fires `DeadLetterQueueNotEmpty` (http://localhost:9090/alerts) when the queue has held a message
for a minute. Grafana shows "Dead-letter queue depth" and "Consumer messages/s".

**Look:** management UI > Queues and Streams > `oae.events.dlq` > Get messages, with "Ack Mode" set to "Nack message
requeue true". The header `x-oae-error` says why, `x-oae-attempts` how often it was tried. The application log has the
same, with the message id.

**Replay** after fixing the cause. In the same UI, open the message, then Queues and Streams > `oae.refunds` > Publish
message, and copy the properties `message_id`, the headers `event-type` and `schema-version`, and the payload. To move
**all** of them at once instead, use a one-off shovel (tested in `cmd`):

```bat
docker exec oae-rabbitmq rabbitmq-plugins enable rabbitmq_shovel rabbitmq_shovel_management
docker exec oae-rabbitmq rabbitmqctl set_parameter shovel replay-dlq "{\"src-protocol\":\"amqp091\",\"src-uri\":\"amqp://\",\"src-queue\":\"oae.events.dlq\",\"dest-protocol\":\"amqp091\",\"dest-uri\":\"amqp://\",\"dest-queue\":\"oae.refunds\",\"src-delete-after\":\"queue-length\"}"
```

The shovel deletes itself when it has moved what was there. A moved message keeps `x-oae-attempts`, so if it fails
again it goes straight back to the dead-letter queue. The empty-body message of the demo always does.

**Discard** (the messages are gone): `docker exec oae-rabbitmq rabbitmqctl purge_queue oae.events.dlq`.
