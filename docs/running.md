# Running and operating it

The one-command setup is in the [README](../README.md#run-it-locally). This page has the rest.

## Run from the IDE or Maven

Needs JDK 21 and Docker.

1. Copy the environment file and adjust if needed (optional: the defaults work):
   ```bash
   cp .env.example .env
   ```
2. Start the app:
   ```bash
   ./mvnw spring-boot:run
   ```
   Spring Boot's Docker Compose support starts Postgres and the observability services. Run `docker compose up -d`
   first to keep them up between app restarts.
3. The API is on `http://localhost:8080`, with Swagger UI at `http://localhost:8080/swagger-ui.html`.

## Run everything in Docker (app included)

```bash
docker compose --profile app up -d --build
```

Builds the image from the [`Dockerfile`](../Dockerfile) (multi-stage, layered, non-root, JRE 21, class data sharing) and
starts Postgres, Redis, RabbitMQ, the app, the demo console, Prometheus, Grafana and Jaeger. The app is on **http://localhost:8081** (8080
stays free for runs from the IDE) and `/actuator/health/readiness` is its healthcheck. The `app` and `frontend` services
are in a compose profile so that running the app from the IDE does not start a second copy.

The **demo console** is on **http://localhost:8088**: nginx serves the React build ([`frontend/`](../frontend/)) and forwards
`/api`, `/actuator/health`, Swagger UI and `/v3/api-docs` to the app, so the browser talks to one origin. The app in Docker
runs with the **`demo` profile** (`SPRING_PROFILES_ACTIVE=demo` in `compose.yaml`): it adds the demo endpoints and the demo
warehouses ([ADR-0011](adr/0011-demo-profile-and-server-side-concurrency-runs.md)). Never use that profile on a public instance.

## Logs

Locally the logs are readable text; every line carries `req=<request id>` (the `X-Request-Id` header, or a generated
one, returned in the response), `trace=<trace id>` (the same id Jaeger shows) and, inside an order, `order=<order id>`.
SQL is not logged by default.

| Profile | Effect |
|---|---|
| `dev` | print every SQL statement and load the demo warehouses and batches (`--spring.profiles.active=dev`) |
| `json` or `prod` | one JSON object per line (Elastic Common Schema), with `requestId`, `orderId`, `traceId`, `spanId` and the business event fields |

What else `prod` changes: [deploy.md](deploy.md#what-the-prod-profile-changes).

## Metrics, dashboards and traces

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

## Rate limiting

`/api/**` is limited per client IP, `/api/demo/**` more strictly and a concurrency run most strictly; settings are in the [README](../README.md#run-it-locally)
and the reasons in [ADR-0012](adr/0012-rate-limiting.md). The buckets are in Redis: `docker compose up -d` starts it on
`127.0.0.1:6379`, and without it the app runs unlimited. To empty all buckets: `docker exec oae-redis redis-cli flushall`.

## Order events (RabbitMQ)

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

## Try the fulfilment strategies

With the app running from Maven with the `dev` profile, [`demo-fulfilment.ps1`](demo-fulfilment.ps1) sends the same
order with `NEAREST`, `FEFO` and `SPLIT` and prints which batches each one used.

## Tests and load tests

```bash
./mvnw verify
```

Tests start their own throwaway Postgres, Redis and RabbitMQ with Testcontainers, so Docker must be running. No local database or
environment variables are needed. Load tests: [`load-tests/README.md`](../load-tests/README.md).

## Configuration

Database connection settings are read from environment variables (see `.env.example`), with local defaults in
`compose.yaml` and `application.properties`. `.env` is gitignored: never commit real credentials.
