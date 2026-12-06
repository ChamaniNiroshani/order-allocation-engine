// Mock mode (VITE_USE_MOCKS=true) exists for one reason: to see the red "Oversell" verdict, which a correct backend never
// produces. It fakes the health badge (?mock=down shows DOWN) and the concurrency run; everything else still calls the
// backend. The page says "Mock data" in the top bar while it is on.
import type { ConcurrencyRunRequest, ConcurrencyRunResponse } from '../api/types'

export async function previewHealth(): Promise<boolean> {
  return new URLSearchParams(window.location.search).get('mock') !== 'down'
}

/** Allocates 3 orders more than the stock covers: the bug the real engine is built to prevent. */
export async function previewConcurrencyRun(request: ConcurrencyRunRequest): Promise<ConcurrencyRunResponse> {
  const durationMs = 1500
  await new Promise((resolve) => setTimeout(resolve, durationMs))
  const allocated = Math.min(request.orders, Math.floor(request.stock / request.quantity) + 3)
  return {
    itemId: '00000000-0000-0000-0000-000000000000',
    allocated,
    rejected: request.orders - allocated,
    contention: 0,
    errors: 0,
    oversell: Math.max(0, allocated * request.quantity - request.stock),
    durationMs,
  }
}
