import { Card } from '../../components/Card'
import type { RunConfig, RunResult, Tally } from '../../api/domain'
import { seconds } from './strategies'
import type { Phase } from './useConcurrencyRun'
import styles from './LiveRunCard.module.css'

const COUNTERS = [
  { key: 'allocated', title: 'Allocated', hint: 'HTTP 201: stock reserved' },
  { key: 'rejected', title: 'Rejected', hint: 'HTTP 409: not enough stock' },
  { key: 'contention', title: 'Contention', hint: 'HTTP 503: busy, retry later' },
  { key: 'error', title: 'Errors', hint: 'Any other server error' },
] as const

const HEADINGS: Record<Phase, string> = { idle: 'Ready', running: 'Running…', finished: 'Finished' }
const NO_COUNTS: Tally = { allocated: 0, rejected: 0, contention: 0, error: 0 }

interface Props {
  phase: Phase
  config: RunConfig | null
  result: RunResult | null
  elapsedMs: number
}

function progressText(phase: Phase, config: RunConfig | null, result: RunResult | null, elapsedMs: number): string {
  if (phase === 'running' && config) return `Firing ${config.orders} orders from the server · ${seconds(elapsedMs)}`
  if (phase === 'finished' && config && result) {
    const answered = Object.values(result.counts).reduce((sum, count) => sum + count, 0)
    return `${answered} / ${config.orders} responses · ${seconds(result.durationMs)}`
  }
  return 'No run yet'
}

export function LiveRunCard({ phase, config, result, elapsedMs }: Props) {
  const counts = result?.counts ?? NO_COUNTS
  const starting = config?.startingStock ?? 0
  const remaining = result?.remaining ?? starting
  const percent = starting > 0 && result ? (remaining / starting) * 100 : phase === 'running' ? 100 : 0

  return (
    <Card label="Live run" className={styles.card}>
      <div className={styles.stock}>
        <div className={styles.header}>
          {phase === 'running' && <span className={styles.spinner} aria-hidden="true" />}
          <h2>{HEADINGS[phase]}</h2>
          <span className={styles.progress}>{progressText(phase, config, result, elapsedMs)}</span>
        </div>
        <div
          className={`${styles.track} ${phase === 'running' ? styles.waiting : ''}`}
          role="meter"
          aria-label="Remaining stock"
          aria-valuemin={0}
          aria-valuemax={starting}
          aria-valuenow={remaining}
        >
          <div className={styles.fill} style={{ width: `${percent}%` }} />
        </div>
        <span className={styles.value} title="Remaining stock">
          {result ? `${remaining} / ${starting}` : config ? `… / ${starting}` : '– / –'}
        </span>
      </div>

      <div className={styles.counters}>
        {COUNTERS.map((counter) => (
          <div key={counter.key} className={styles.counter} title={counter.hint}>
            <span className={styles.counterTitle}>{counter.title}</span>
            <span className={`${styles.count} ${styles[counter.key]}`}>{counts[counter.key]}</span>
          </div>
        ))}
      </div>

      <p className={styles.note}>
        The server sends these orders, not your browser: a browser opens only about 6 connections at a time, so it could not
        send them at once.
      </p>
    </Card>
  )
}
