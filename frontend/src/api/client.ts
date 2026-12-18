// The only place that talks to the backend. Relative URLs only: in development Vite proxies them (vite.config.ts), in
// Docker nginx does, so the browser never needs a backend address and there is no CORS.
import type {
  ProblemBody,
  BatchResponse,
  ConcurrencyRunRequest,
  ConcurrencyRunResponse,
  CustomerTier,
  DemoResetResponse,
  FulfilmentResponse,
  HistoryEntry,
  InventoryResponse,
  OrderResponse,
  PageResponse,
  StrategyType,
  WarehouseResponse,
} from './types'
import type { PaymentOutcome } from './domain'
import { previewConcurrencyRun, previewHealth, previewRateLimit } from '../mocks/preview'

/** Mock mode exists to preview states that are hard to produce for real (see mocks/preview.ts). */
export const USE_MOCKS = import.meta.env.VITE_USE_MOCKS === 'true'

/** The request never got an answer: the backend is down, or the network is. */
export class NetworkError extends Error {
  constructor() {
    super('The backend cannot be reached')
    this.name = 'NetworkError'
  }
}

/** The backend answered with a status the caller did not expect. */
export class ApiRequestError extends Error {
  readonly status: number
  readonly retryAfterSeconds: number | null

  constructor(status: number, message: string, retryAfterSeconds: number | null = null) {
    super(message)
    this.name = 'ApiRequestError'
    this.status = status
    this.retryAfterSeconds = retryAfterSeconds
  }
}

/** 429: the client has to wait before it asks again. */
export class RateLimitedError extends ApiRequestError {
  declare readonly retryAfterSeconds: number
  /** When the waiting is over (epoch milliseconds), so that every countdown of this error agrees. */
  readonly retryAt: number

  constructor(retryAfterSeconds: number) {
    super(429, 'Too many requests', retryAfterSeconds)
    this.name = 'RateLimitedError'
    this.retryAt = Date.now() + retryAfterSeconds * 1000
  }
}

interface Reply {
  status: number
  body: unknown
  retryAfterSeconds: number | null
}

interface RequestOptions {
  body?: unknown
  headers?: Record<string, string>
}

/** The only places this client may call: our own API and the health endpoints, on the page's own origin. */
const ALLOWED_PATH_PREFIXES = ['/api/', '/actuator/']

/**
 * Refuses any path that could lead the request somewhere else. `//host` and `/\host` are protocol-relative URLs, a
 * scheme (`https:`) names another origin, and dot segments climb out of /api/. Every legitimate path is a fixed string
 * with its dynamic parts encoded (encodeURIComponent, URLSearchParams), so none of these can occur in one.
 */
function assertApiPath(path: string): void {
  const pathname = path.split('?', 1)[0]
  const allowed = ALLOWED_PATH_PREFIXES.some((prefix) => pathname.startsWith(prefix))
  const escapes =
    pathname.startsWith('//') ||
    /[:\\#\s]/.test(pathname) ||
    /(^|\/)(\.|%2e){1,2}(\/|$)/i.test(pathname) ||
    path.includes('#')
  if (!allowed || escapes) {
    throw new Error(`Refusing to send a request to ${JSON.stringify(path)}: only same-origin ${ALLOWED_PATH_PREFIXES.join(' and ')} paths are allowed`)
  }
}

/** A count, size, page number or quantity: a finite, non-negative whole number, or nothing is sent. */
function count(name: string, value: number): number {
  if (!Number.isSafeInteger(value) || value < 0) {
    throw new RangeError(`${name} must be a finite non-negative integer, got ${String(value)}`)
  }
  return value
}

/** The path with a query string built by URLSearchParams, so no value can add a parameter or end the query. */
function withQuery(path: string, params: Record<string, string | number>): string {
  const query = new URLSearchParams()
  for (const [name, value] of Object.entries(params)) query.set(name, String(value))
  const text = query.toString()
  return text ? `${path}?${text}` : path
}

async function send(method: string, path: string, options: RequestOptions = {}): Promise<Reply> {
  assertApiPath(path)
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }

  if (USE_MOCKS) {
    const limited = previewRateLimit(method)
    if (limited) return { status: 429, body: null, retryAfterSeconds: limited.retryAfterSeconds }
  }

  let response: Response
  try {
    response = await fetch(path, {
      method,
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    })
  } catch {
    throw new NetworkError()
  }

  const text = await response.text()
  let body: unknown = null
  if (text) {
    try {
      body = JSON.parse(text)
    } catch {
      body = null // not JSON (an error page from a proxy, say): the status still says what happened
    }
  }
  const retryAfter = Number.parseInt(response.headers.get('Retry-After') ?? '', 10)
  return { status: response.status, body, retryAfterSeconds: Number.isFinite(retryAfter) ? retryAfter : null }
}

/** The backend's own message when it sent one, otherwise plain English for the status. */
function messageFor(reply: Reply): string {
  // the problem body's `detail` first (RFC 9457), then `message`, which every error of this API has
  const body = reply.body as Partial<ProblemBody> | null
  const message = body?.detail || body?.message
  if (message) return message
  switch (reply.status) {
    case 400: return 'The request was not accepted.'
    case 404: return 'Not found.'
    case 409: return 'The request conflicts with the current state.'
    case 422: return 'This Idempotency-Key was already used for a different request.'
    case 502: return 'The payment provider did not answer.'
    case 503: return 'The service is busy, or its database cannot be reached.'
    default: return reply.status >= 500 ? 'The server failed to handle the request.' : 'Unexpected response.'
  }
}

/** Used when a 429 does not say how long to wait. */
const DEFAULT_RETRY_AFTER_SECONDS = 1

function fail(reply: Reply): never {
  if (reply.status === 429) throw new RateLimitedError(reply.retryAfterSeconds ?? DEFAULT_RETRY_AFTER_SECONDS)
  throw new ApiRequestError(reply.status, messageFor(reply), reply.retryAfterSeconds)
}

function expect<T>(reply: Reply, ...statuses: number[]): T {
  if (statuses.includes(reply.status)) return reply.body as T
  return fail(reply)
}

/** With the demo profile off, /api/demo/** is a 404: say what to do instead of "Not found". */
function expectDemo<T>(reply: Reply, ...statuses: number[]): T {
  if (reply.status === 404) {
    throw new ApiRequestError(404, 'The demo features are switched off. Start the backend with the demo profile.')
  }
  return expect<T>(reply, ...statuses)
}

export interface CheckoutInput {
  itemId: string
  quantity: number
  /** Created by the caller: a retry must send the SAME key. */
  idempotencyKey: string
  /** Honoured only by a backend running with the demo profile. */
  payment?: PaymentOutcome
}

export interface FulfilInput {
  sku: string
  quantity: number
  lat: number
  lon: number
  tier: CustomerTier
  /** Left out: the backend uses the customer tier's default and says which one it used. */
  strategy?: StrategyType
  idempotencyKey: string
}

export const api = {
  /** True when /actuator/health/readiness says UP (that includes the database). */
  async health(): Promise<boolean> {
    if (USE_MOCKS) return previewHealth()
    try {
      const reply = await send('GET', '/actuator/health/readiness')
      return reply.status === 200 && (reply.body as { status?: string } | null)?.status === 'UP'
    } catch {
      return false
    }
  },

  // ---- inventory ----
  async createItem(stock: number): Promise<InventoryResponse> {
    return expect(await send('POST', '/api/inventory', { body: { quantityAvailable: count('stock', stock) } }), 201)
  },

  async listItems(page = 0, size = 50): Promise<PageResponse<InventoryResponse>> {
    const path = withQuery('/api/inventory', { page: count('page', page), size: count('size', size) })
    return expect(await send('GET', path), 200)
  },

  async getItem(itemId: string): Promise<InventoryResponse> {
    return expect(await send('GET', `/api/inventory/${encodeURIComponent(itemId)}`), 200)
  },

  // ---- checkout saga ----
  /**
   * All five answers are a result, not a failure: 201 confirmed, 202 a replay while the saga is still running, 402 declined,
   * 409 not enough stock, 502 payment timed out. Anything else throws.
   */
  async checkout(input: CheckoutInput): Promise<{ status: number; order: OrderResponse }> {
    const headers: Record<string, string> = { 'Idempotency-Key': input.idempotencyKey }
    if (input.payment) headers['X-Demo-Payment'] = input.payment
    const reply = await send('POST', '/api/checkout', { headers, body: { itemId: input.itemId, quantityRequested: count('quantity', input.quantity) } })
    return { status: reply.status, order: expect<OrderResponse>(reply, 201, 202, 402, 409, 502) }
  },

  async orderHistory(orderId: string): Promise<HistoryEntry[]> {
    return expect(await send('GET', `/api/orders/${encodeURIComponent(orderId)}/history`), 200)
  },

  // ---- concurrency demo ----
  /** Runs on the server: the call returns when every order has been answered. */
  async runConcurrency(request: ConcurrencyRunRequest): Promise<ConcurrencyRunResponse> {
    count('stock', request.stock)
    count('orders', request.orders)
    count('quantity', request.quantity)
    if (USE_MOCKS) {
      const limited = previewRateLimit('POST')
      if (limited) throw new RateLimitedError(limited.retryAfterSeconds)
      return previewConcurrencyRun(request)
    }
    return expectDemo(await send('POST', '/api/demo/concurrency-runs', { body: request }), 200)
  },

  // ---- warehouses ----
  async listWarehouses(): Promise<WarehouseResponse[]> {
    return expect(await send('GET', '/api/warehouses'), 200)
  },

  async listBatches(sku?: string): Promise<BatchResponse[]> {
    return expect(await send('GET', sku ? withQuery('/api/batches', { sku }) : '/api/batches'), 200)
  },

  /** 201 allocated and 409 rejected are both answers. The order is stored either way. */
  async fulfil(input: FulfilInput): Promise<{ status: number; fulfilment: FulfilmentResponse }> {
    const body = {
      sku: input.sku,
      quantity: count('quantity', input.quantity),
      deliveryLat: input.lat,
      deliveryLon: input.lon,
      customerTier: input.tier,
      ...(input.strategy ? { strategy: input.strategy } : {}),
    }
    const reply = await send('POST', '/api/fulfilments', { headers: { 'Idempotency-Key': input.idempotencyKey }, body })
    return { status: reply.status, fulfilment: expect<FulfilmentResponse>(reply, 201, 409) }
  },

  async resetDemo(): Promise<DemoResetResponse> {
    return expectDemo(await send('POST', '/api/demo/reset'), 200)
  },
}
