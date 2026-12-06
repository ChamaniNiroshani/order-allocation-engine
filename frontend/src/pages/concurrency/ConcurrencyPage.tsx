import { ErrorBanner } from '../../components/ErrorBanner'
import { PageHeader } from '../../components/PageHeader'
import { UnreachableBanner } from '../../components/UnreachableBanner'
import { LiveRunCard } from './LiveRunCard'
import { RunsTable } from './RunsTable'
import { SetupCard } from './SetupCard'
import { useConcurrencyRun } from './useConcurrencyRun'
import { VerdictCard } from './VerdictCard'
import styles from './ConcurrencyPage.module.css'

export function ConcurrencyPage({ backendUp }: { backendUp: boolean }) {
  const { phase, config, result, summary, history, error, elapsedMs, start, reset } = useConcurrencyRun()

  return (
    <div className={styles.page}>
      <PageHeader title="Concurrency demo" subtitle="Fire many orders at once against limited stock. Oversell must stay at 0." />

      <SetupCard running={phase === 'running'} disabled={!backendUp} onStart={start} onReset={reset} />
      {error !== null && <ErrorBanner error={error} />}
      <LiveRunCard phase={phase} config={config} result={result} elapsedMs={elapsedMs} />
      {phase === 'finished' && summary && <VerdictCard summary={summary} />}
      <RunsTable runs={history} />

      {!backendUp && <UnreachableBanner />}
    </div>
  )
}
