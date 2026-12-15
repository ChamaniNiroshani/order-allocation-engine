# ADR-0011: Demo features behind a profile, and concurrency runs on the server

Date: 2026-12-06
Status: Accepted

## Context

The demo console (`frontend/`) has to show the engine working: that it never oversells under concurrent load, that the
three locking strategies behave differently, and that a failed payment is undone. Three things stood in the way:

- The locking strategy and the fake payment outcome are server settings (`allocation.locking-mode`,
  `payment.fake.*`), not request fields, so a page cannot choose them.
- A browser opens about **6 connections per host** over HTTP/1.1. A page that "fires 200 orders at once" would send 6
  at a time, and the optimistic strategy would show almost no contention. The demo would understate the very thing it
  is meant to show.
- Letting any caller choose how stock is locked, or force a payment to fail, is not something a real deployment
  should allow.

## Options considered

1. **Fire the orders from the browser.** No backend change. Not concurrent in the sense that matters (see above), and the
   result would be a property of the browser's connection limit.
2. **A load tool behind the page** (k6 or a script). Truly concurrent, but another moving part to start, and the result
   has to be carried back to the page.
3. **One endpoint that runs the load inside the backend**, plus per-request headers for the strategy and the payment
   outcome, all behind `demo.enabled`.

## Decision

`demo.enabled` (default **false**, true only in the `demo` profile) switches on four things: the headers
`X-Demo-Locking-Mode` and `X-Demo-Payment`, `POST /api/demo/concurrency-runs`, and `POST /api/demo/reset`, which puts the
warehouse demo data back to the dev seed. A run creates an item and sends the
orders from a bounded pool of server threads (`demo.concurrency-threads`, default 8, below the connection pool), through
the same facade `POST /api/orders` uses, one run at a time (a second gets 409 Conflict). It reports how many orders were
allocated, rejected, gave up under contention or failed, and the oversell, which is read from the allocation rows in
the database and not from the responses.

With demo off, the filter and the controller do not exist, every `/api/demo/**` path is a 404 and the headers are
ordinary unknown headers. Tests cover both states.

## Consequences

- The page shows real concurrency, measured where the locks are, and the numbers are honest about it: the requests do not
  cross the network.
- The pool bounds the concurrency: a run with 500 orders has at most 8 in flight, not 500. That is enough to make
  the optimistic strategy retry, and it keeps a run from exhausting the connection pool.
- The `demo` profile must not run on a public instance. Anyone who can reach it can change how stock is locked.
- The headers use a thread-local (`DemoContext`). Work handed to another thread has to carry the value across by hand.
