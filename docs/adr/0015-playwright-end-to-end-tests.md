# ADR-0015: End-to-end tests with Playwright, against the real stack

Date: 2026-12-20
Status: Accepted

## Context

The Java code is covered by unit and Testcontainers tests. Nothing tested what a user of the demo console does: the React
screens, the nginx forwarding, the demo profile and the Compose wiring between them. A change to an API field, an nginx
location or a header could break the console while every test stayed green.

The constraints: the console talks to one rate-limited backend (5 concurrency runs a minute, shared by everyone behind
nginx), and the tests have to run on a free CI runner without flaking.

## Options considered

Tool:

1. **Selenium WebDriver.** Long established, many browsers and languages. Waiting is mostly written by hand, the driver
   and browser have to be kept in step, and a runner, assertions and failure artifacts are separate choices.
2. **Cypress.** Good debugging experience. Tests run inside the browser and use their own command chaining rather than
   plain `async`/`await`.
3. **Playwright.** Locators and `expect` wait by themselves, one package brings the runner, assertions, the browser
   download and traces, and it is TypeScript like the console.

What the tests run against:

1. **A mocked API** (intercepted requests or the console's mock mode). Fast and able to produce any state, but it tests
   the screens against our idea of the backend, which is exactly what can be wrong.
2. **The real Compose stack.** Slower to start and the data and rate limits are shared, but a pass means the parts work
   together.

## Decision

Playwright with `@playwright/test`, Chromium only, against the real stack: browser, nginx, backend and PostgreSQL, with
nothing mocked.

## Consequences

- A broken contract, nginx rule or demo setting fails the pull request.
- The tests are few and follow whole user journeys. Edge cases stay in the Java tests, where they are cheap.
- They run one at a time with no retries: the rate-limit bucket and the demo data are shared. A suite run uses 3 of the
  5 concurrency runs a minute, so a second run has to wait about a minute.
- A state the real backend does not produce (an oversell, an outage) is not covered here. A payment timeout could be
  produced, but has no end-to-end test yet.
- Only Chromium: a problem specific to Firefox or Safari would go unnoticed.
- CI has one more job, which builds and starts the stack. It runs beside the others and does not delay them.
- A local run deletes fulfilment orders (the demo reset) and adds inventory items.
