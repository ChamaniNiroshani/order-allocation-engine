// Shapes of the Spring Boot API (what goes over the wire). Keep in step with the Java DTOs in ../src/main/java.
// What the screens show is in ./domain.ts.

/** allocation.locking-mode (LockingMode.java) */
export type LockingMode = 'PESSIMISTIC' | 'OPTIMISTIC' | 'ATOMIC_UPDATE'

export type CustomerTier = 'PRIORITY' | 'STANDARD'
export type StrategyType = 'NEAREST' | 'FEFO' | 'SPLIT'

/** The body of every error response: `message` is always there; the problem bodies (409 for a run in progress, 429) also have `detail`. */
export interface ProblemBody {
  timestamp: string
  status: number
  error: string
  message: string
  /** RFC 9457: what happened, in a sentence. Same text as `message`. */
  detail?: string
  title?: string
}

/** One page of a list. Pages count from 0. */
export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

// ---- inventory and orders -------------------------------------------------------------------------------------

export interface InventoryResponse {
  itemId: string
  quantityAvailable: number
  quantityReserved: number
  version: number
}

/** Body of POST /api/checkout (201, 202, 402, 409, 502) */
export interface OrderResponse {
  orderId: string
  status: string
  quantityAllocated: number
  reason: string | null
}

/** What the audit log keeps of an order at one moment. */
export interface OrderState {
  status: string
  quantity: number
  paymentId?: string
  reason?: string
}

/** GET /api/orders/{id}/history, oldest first. Status changes have an action like "RESERVED->PAID". */
export interface HistoryEntry {
  action: string
  beforeState: OrderState | null
  afterState: OrderState | null
  timestamp: string
}

// ---- demo (only when the backend runs with demo.enabled=true) -------------------------------------------------

export interface ConcurrencyRunRequest {
  stock: number
  orders: number
  quantity: number
  lockingMode: LockingMode
}

export interface ConcurrencyRunResponse {
  itemId: string
  allocated: number
  rejected: number
  contention: number
  errors: number
  /** Units allocated beyond the starting stock. A correct engine always reports 0. */
  oversell: number
  durationMs: number
}

export interface DemoResetResponse {
  warehouses: number
  batches: number
}

// ---- warehouses and fulfilment --------------------------------------------------------------------------------

export interface WarehouseResponse {
  id: string
  name: string
  lat: number
  lon: number
}

export interface BatchResponse {
  id: string
  sku: string
  warehouseId: string
  qtyAvailable: number
  qtyReserved: number
  expiryDate: string | null
  version: number
}

export interface FulfilmentLine {
  batchId: string
  warehouseId: string
  quantity: number
}

export interface FulfilmentResponse {
  id: string
  sku: string
  quantity: number
  deliveryLat: number
  deliveryLon: number
  customerTier: CustomerTier
  strategy: StrategyType
  status: 'ALLOCATED' | 'FAILED'
  failureReason: string | null
  createdAt: string
  lines: FulfilmentLine[]
}
