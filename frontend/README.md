# Demo console

React + TypeScript + Vite frontend for the Order Allocation Engine.

**Status:** the Concurrency, Checkout saga and Warehouses pages run on mock data (`src/mocks/`). They do not call the backend yet, so nothing they
show is evidence about the backend. About is static text (`src/pages/about/content.ts`); drop `public/architecture.png` in to fill its diagram slot.

```bash
npm install
npm run dev      # http://localhost:5173
npm run build    # static files in dist/
npm run lint
```

- Preview states: `/?mock=down` (backend unreachable) and `/?mock=oversell` (red verdict).
- The dev server proxies `/api`, `/actuator` and Swagger to `http://localhost:8080`; set `BACKEND_URL` to change it.
  The Swagger link therefore needs the backend running.

## Open point before wiring the API

The locking strategy is a server setting (`allocation.locking-mode`), not a request field, and no endpoint reports
it. The strategy selector cannot change the real backend as it is today.

The payment outcome (approve, decline, time out) is the same kind of problem: the fake gateway decides from the
server settings `payment.fake.failure-rate` and `payment.fake.timeout-rate`, not from the request.

The Warehouses page needs API work too:

- `/api/warehouses` and `/api/batches` only accept POST, so the map and the stock table cannot be read from the backend.
- `POST /api/fulfilments` really allocates stock, so calling it once per strategy would make each one see less stock.
  A comparison needs a dry-run endpoint.
- Nothing can reset the demo data.

Until then `src/mocks/warehouses.ts` holds a copy of the three Java strategy rules. Keep them in step.
