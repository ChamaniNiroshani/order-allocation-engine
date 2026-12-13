# Demo console

React + TypeScript + Vite frontend for the Order Allocation Engine. Every screen talks to the real backend through one
typed client ([`src/api/client.ts`](src/api/client.ts)), with relative URLs only: Vite proxies them in development, nginx
does in Docker, so there is no CORS and no backend address in the code.

| Screen | Calls |
|---|---|
| Health badge | `GET /actuator/health/readiness`, every 10 s |
| Concurrency | `POST /api/demo/concurrency-runs`, `GET /api/inventory/{id}` |
| Checkout saga | `GET/POST /api/inventory`, `POST /api/checkout` (with `X-Demo-Payment`), `GET /api/orders/{id}/history` |
| Warehouses | `GET /api/warehouses`, `GET /api/batches`, `POST /api/fulfilments` (one per strategy), `POST /api/demo/reset` |

The three strategies are decided by the backend. The page only shows what it answered.

## Run it (development)

Start the backend with the **demo profile** (it switches on the demo endpoints and loads the demo warehouses), then the console:

```powershell
# terminal 1, repository root: PostgreSQL, Redis (rate limiting) and the backend
docker compose up -d postgres redis
$env:SPRING_PROFILES_ACTIVE = "demo"; $env:SPRING_DOCKER_COMPOSE_ENABLED = "false"
.\mvnw.cmd spring-boot:run

# terminal 2, in frontend/
npm install      # first time only
npm run dev      # http://localhost:5173
```

The dev server proxies `/api`, `/actuator` and Swagger to `http://localhost:8080`; set `BACKEND_URL` to change it.

```bash
npm run lint
npm run build    # static files in dist/
```

## Without the demo profile

The backend still works, but the demo pieces say so instead of failing quietly: the Concurrency and Warehouses pages show
"The demo features are switched off", and Checkout shows a notice when the payment outcome you chose was ignored.

## Mock mode

`VITE_USE_MOCKS=true npm run dev` fakes only what is hard to produce for real: the concurrency run (it over-allocates by 3,
for the red **Oversell** verdict a correct backend never produces), the health badge (`/?mock=down`) and the rate limit
(`/?mock=429`: every POST is answered 429, to see the countdown and the disabled buttons). "Mock data" shows in the top bar
while it is on. Everything else still calls the backend.

## Things to know

- A run is sent **by the server**: a browser opens about 6 connections per host over HTTP/1.1, so it cannot send 200 orders at once
  (ADR-0011).
- Comparing strategies resets the demo data before each call, because a real allocation takes stock and would starve the next
  strategy. The stock table afterwards is the seed again.
- The checkout timeline replays the order's audit rows one by one so it can be watched. The times shown are the real ones.
- Runs, checkouts and comparisons are kept in the page only. There is no API to list them.
