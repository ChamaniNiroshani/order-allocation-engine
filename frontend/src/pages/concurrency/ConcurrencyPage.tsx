import { useState } from 'react'
import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { initialHistory, summarize } from '../../mocks/concurrency'
import { LiveRunCard } from './LiveRunCard'
import { RunsTable } from './RunsTable'
import { SetupCard } from './SetupCard'
import { useMockRun } from './useMockRun'
import { VerdictCard } from './VerdictCard'
import styles from './ConcurrencyPage.module.css'

interface Props {
  backendUp: boolean
  forceOversell: boolean
}

export function ConcurrencyPage({ backendUp, forceOversell }: Props) {
  const [history, setHistory] = useState(initialHistory)
  const { run, phase, elapsedMs, responses, start, reset } = useMockRun(
    (summary) => setHistory((previous) => [summary, ...previous].slice(0, 5)),
    forceOversell,
  )

  return (
    <div className={styles.page}>
      <PageHeader title="Concurrency demo" subtitle="Fire many orders at once against limited stock. Oversell must stay at 0." />

      <SetupCard running={phase === 'running'} disabled={!backendUp} onStart={start} onReset={reset} />
      <LiveRunCard run={run} phase={phase} responses={responses} elapsedMs={elapsedMs} />
      {phase === 'finished' && run && <VerdictCard summary={summarize(run)} />}
      <RunsTable runs={history} />

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
