import { useEffect, useState } from 'react'
import { RateLimitedError } from './client'

/** Whole seconds until the request that failed with this error may be sent again; 0 if it is not a 429, or time is up. */
export function useRetryCountdown(error: unknown): number {
  const limited = error instanceof RateLimitedError ? error : null
  const [now, setNow] = useState(() => Date.now())

  useEffect(() => {
    if (!limited) return
    const timer = setInterval(() => {
      setNow(Date.now())
      if (Date.now() >= limited.retryAt) clearInterval(timer)
    }, 250)
    return () => clearInterval(timer)
  }, [limited])

  if (!limited) return 0
  // until the first tick `now` can be older than the error itself
  const from = Math.max(now, limited.retryAt - limited.retryAfterSeconds * 1000)
  return Math.max(0, Math.ceil((limited.retryAt - from) / 1000))
}
