import { useEffect, useState } from 'react'
import { createMockRun, summarize } from '../../mocks/concurrency'
import type { MockRun, RunConfig, RunSummary } from '../../mocks/concurrency'

export type Phase = 'idle' | 'running' | 'finished'

/**
 * Plays a mock run in real time. This is the part to replace with fetch calls later.
 * onFinish must keep working if it is the one captured when the run started.
 */
export function useMockRun(onFinish: (summary: RunSummary) => void, forceOversell: boolean) {
  const [run, setRun] = useState<MockRun | null>(null)
  const [elapsedMs, setElapsedMs] = useState(0)

  useEffect(() => {
    if (!run) return
    const startedAt = performance.now()
    const timer = setInterval(() => {
      const elapsed = Math.min(performance.now() - startedAt, run.durationMs)
      setElapsedMs(elapsed)
      if (elapsed >= run.durationMs) {
        clearInterval(timer)
        onFinish(summarize(run))
      }
    }, 50)
    return () => clearInterval(timer)
    // only a new run restarts the timer
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [run])

  const phase: Phase = !run ? 'idle' : elapsedMs < run.durationMs ? 'running' : 'finished'
  const responses = run ? Math.floor((elapsedMs / run.durationMs) * run.outcomes.length) : 0

  function start(config: RunConfig) {
    setElapsedMs(0)
    setRun(createMockRun(config, forceOversell))
  }

  function reset() {
    setElapsedMs(0)
    setRun(null)
  }

  return { run, phase, elapsedMs, responses, start, reset }
}
