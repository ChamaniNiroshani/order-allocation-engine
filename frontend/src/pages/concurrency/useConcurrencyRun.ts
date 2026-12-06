import { useEffect, useRef, useState } from 'react'
import { api } from '../../api/client'
import type { RunConfig, RunResult, RunSummary } from '../../api/domain'

export type Phase = 'idle' | 'running' | 'finished'

const HISTORY_SIZE = 5

/**
 * One concurrency run: the server fires the orders (POST /api/demo/concurrency-runs) and answers when all of them have an
 * answer, so there is no progress to follow, only the time that passes and then the result.
 */
export function useConcurrencyRun() {
  const [phase, setPhase] = useState<Phase>('idle')
  const [config, setConfig] = useState<RunConfig | null>(null)
  const [result, setResult] = useState<RunResult | null>(null)
  const [summary, setSummary] = useState<RunSummary | null>(null)
  const [history, setHistory] = useState<RunSummary[]>([])
  const [error, setError] = useState<unknown>(null)
  const [elapsedMs, setElapsedMs] = useState(0)
  const startedAt = useRef(0)

  useEffect(() => {
    if (phase !== 'running') return
    const timer = setInterval(() => setElapsedMs(performance.now() - startedAt.current), 100)
    return () => clearInterval(timer)
  }, [phase])

  async function start(next: RunConfig) {
    setConfig(next)
    setResult(null)
    setSummary(null)
    setError(null)
    setElapsedMs(0)
    startedAt.current = performance.now()
    setPhase('running')

    try {
      const run = await api.runConcurrency({
        stock: next.startingStock,
        orders: next.orders,
        quantity: next.quantity,
        lockingMode: next.strategy,
      })

      // What the item really has left. If it cannot be read, work it out from the allocations.
      let remaining = Math.max(0, next.startingStock - run.allocated * next.quantity)
      try {
        remaining = (await api.getItem(run.itemId)).quantityAvailable
      } catch {
        /* keep the computed value */
      }

      const counts = { allocated: run.allocated, rejected: run.rejected, contention: run.contention, error: run.errors }
      const finished: RunSummary = { ...counts, id: run.itemId, config: next, oversell: run.oversell, durationMs: run.durationMs }
      setResult({ itemId: run.itemId, counts, remaining, oversell: run.oversell, durationMs: run.durationMs })
      setSummary(finished)
      setHistory((previous) => [finished, ...previous].slice(0, HISTORY_SIZE))
      setPhase('finished')
    } catch (failure) {
      setError(failure)
      setConfig(null)
      setPhase('idle')
    }
  }

  function reset() {
    setPhase('idle')
    setConfig(null)
    setResult(null)
    setSummary(null)
    setError(null)
    setElapsedMs(0)
  }

  return { phase, config, result, summary, history, error, elapsedMs, start, reset }
}
