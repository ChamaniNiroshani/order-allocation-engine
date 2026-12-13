# ADR-0012: Rate limiting per client IP, with token buckets in Redis

Date: 2026-12-13
Status: Accepted

## Context

The API has no authentication, so before it is exposed publicly something has to stop one client from using it up. The
demo endpoints are the worst case: one `POST /api/demo/concurrency-runs` fires hundreds of orders. The limit has to hold
when more than one instance runs behind a load balancer, and the limiter must not become the reason the API is down.

## Options considered

1. **Token bucket in each instance's memory.** No new infrastructure and no network call. But each instance counts on its
   own: with N instances a client gets up to N times the limit, and a restart forgets everything.
2. **Fixed window counter in Redis (`INCR` + `EXPIRE`).** Shared and simple. But a client can send a full limit at the end
   of one window and another at the start of the next, twice the limit within moments.
3. **Token bucket in Redis (Bucket4j over Lettuce).** Shared, allows a burst up to the capacity and then a steady rate,
   and can say how long to wait. Needs Redis, and each limited request costs a round trip to it (two when buckets are
   contended, since Bucket4j updates with compare-and-swap).
4. **Limit in front of the application (nginx, ALB, AWS WAF).** Rejects traffic before it costs the application anything.
   An ALB has no rate limiting of its own; WAF rate rules count over windows of minutes and are not what the local stack
   runs, so the behaviour could not be tested here.

## Decision

Option 3: a servlet filter takes one token per request from a bucket in Redis, keyed `rl:<policy>:<client IP>`.

| Policy | Paths | Default |
|---|---|---|
| `demo-heavy` | `POST /api/demo/concurrency-runs` | 5 requests, refilled over 1 minute |
| `demo` | every other `/api/demo/**` | 30 requests, refilled over 1 minute |
| `api` | every other `/api/**` | 120 requests, refilled over 1 minute |

Each policy has its own bucket, so using one up does not touch the others.

### Limits follow request cost

One number for all demo endpoints has to be low enough for the most expensive one, and then it is too low for the rest.
A concurrency run fires hundreds of orders, so it gets 5 a minute. A reset reloads a small seed data set, and the demo
console needs four of them for one warehouse comparison, so it stays with the other demo calls at 30 a minute (seven
comparisons). A new endpoint under `/api/demo/**` starts in `demo`; one that is expensive has to be added to
`demo-heavy`.

Actuator, Swagger UI and the frontend's files are not limited. A refused request gets 429 with `Retry-After` (whole
seconds, rounded up), `X-RateLimit-Remaining` and a problem body. A bucket expires from Redis shortly after it would be
full again.

### Fail open

If Redis does not answer within `rate-limit.redis-timeout` (500 ms), the request goes through. It is counted as
`rate_limit_requests_total{outcome="bypassed"}` and warned about at most once a minute. Failing closed would turn a Redis
outage into an outage of the whole API, which is a worse trade for what is protected here. The cost: while Redis is down
there is no limit, so a bypass rate above zero needs attention. For the same reason Redis is not part of
`/actuator/health` (the Spring Data Redis starter, which would add it, is not used).

### Which address is the client

By default, the address of the connection. `X-Forwarded-For` is ignored, because any caller can write it. Behind a load
balancer set `rate-limit.trust-forwarded-for=true`: the **right-most** entry is used, the one the load balancer appended.
The resolver reads the request as the server received it, because Spring's `ForwardedHeaderFilter` (on in the `prod`
profile) would otherwise report the left-most, client-chosen entry as the remote address.

## Consequences

- All instances sharing a Redis enforce one limit (`RedisRateLimiterTest`).
- Redis is one more service to run. Without it the application works, unlimited.
- **Trust setting.** `trust-forwarded-for=true` is right for exactly ONE proxy, and only if the application cannot be
  reached around it. With a CDN or a second proxy in front, the right-most entry is that proxy and its users share one
  bucket. With the load balancer's client port preservation on, the entry is `ip:port`, which is not accepted, so every
  client would be counted as the load balancer. With trust off behind a proxy, everyone shares the proxy's bucket.
- In the compose stack the demo console's requests reach the app from nginx, so all its users share one bucket.
- Users behind one NAT share a limit; a client with many addresses (an IPv6 network, a botnet) gets many limits. This is
  not protection against a distributed attack.
- A client can call the reset 30 times a minute. It rewrites the demo warehouses and batches each time, which is
  acceptable for demo data and would not be for real data (the demo profile is what exposes it).
- Buckets are refilled by the application's clock, so instances need synchronized clocks.
- Load tests send everything from one address: they run with `rate-limit.enabled=false`.
- Follow-up for the AWS step: provide Redis (ElastiCache) and set `SPRING_DATA_REDIS_HOST` and
  `RATE_LIMIT_TRUST_FORWARDED_FOR=true`.
