import { useEffect, useState } from 'react'
import { api } from './client'

export type Health = 'checking' | 'up' | 'down'

const POLL_MS = 10_000

/** Polls /actuator/health/readiness: every 10 s, and again when the tab becomes visible. */
export function useBackendHealth(): Health {
  const [health, setHealth] = useState<Health>('checking')

  useEffect(() => {
    let alive = true

    async function check() {
      const up = await api.health()
      if (alive) setHealth(up ? 'up' : 'down')
    }

    void check()
    const timer = setInterval(check, POLL_MS)
    const onVisible = () => {
      if (document.visibilityState === 'visible') void check()
    }
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      alive = false
      clearInterval(timer)
      document.removeEventListener('visibilitychange', onVisible)
    }
  }, [])

  return health
}
