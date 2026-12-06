import { ApiRequestError, NetworkError } from './client'

export interface ErrorView {
  /** The HTTP status, or null when the backend never answered. */
  status: number | null
  message: string
  retryAfterSeconds: number | null
}

/** What to show for anything a request can throw. */
export function describeError(error: unknown): ErrorView {
  if (error instanceof ApiRequestError) {
    return { status: error.status, message: error.message, retryAfterSeconds: error.retryAfterSeconds }
  }
  if (error instanceof NetworkError) {
    return { status: null, message: 'The backend cannot be reached. Check that it is running.', retryAfterSeconds: null }
  }
  return { status: null, message: 'Something went wrong in the page.', retryAfterSeconds: null }
}
