// Shapes of the Spring Boot API. Keep in step with the Java DTOs in ../src/main/java.

/** allocation.locking-mode (LockingMode.java) */
export type LockingMode = 'PESSIMISTIC' | 'OPTIMISTIC' | 'ATOMIC_UPDATE'

/** POST /api/inventory */
export interface CreateInventoryRequest {
  quantityAvailable: number
}

export interface InventoryResponse {
  itemId: string
  quantityAvailable: number
  quantityReserved: number
  version: number
}

/** POST /api/orders, with an Idempotency-Key header */
export interface CreateOrderRequest {
  itemId: string
  quantityRequested: number
}

/** Body of both 201 (allocated) and 409 (not enough stock) */
export interface OrderResponse {
  orderId: string
  status: string
  quantityAllocated: number
  reason: string | null
}

/** Body of 400, 404, 422, 500, 503 (GlobalExceptionHandler) */
export interface ApiError {
  timestamp: string
  status: number
  error: string
  message: string
}
