import { Card } from '../../components/Card'
import { tally } from '../../mocks/concurrency'
import type { MockRun } from '../../mocks/concurrency'
import { seconds } from './strategies'
import type { Phase } from './useMockRun'
import styles from './LiveRunCard.module.css'

const COUNTERS = [
  { key: 'allocated', title: 'Allocated', hint: 'HTTP 201: stock reserved' },
  { key: 'rejected', title: 'Rejected', hint: 'HTTP 409: not enough stock' },
  { key: 'contention', title: 'Contention', hint: 'HTTP 503: busy, retry later' },
  { key: 'error', title: 'Errors', hint: 'Any other server error' },
] as const

const HEADINGS: Record<Phase, string> = { idle: 'Ready', running: 'Running…', finished: 'Finished' }

interface Props {
  run: MockRun | null
  phase: Phase
  responses: number
  elapsedMs: number
}

export function LiveRunCard({ run, phase, responses, elapsedMs }: Props) {
  const counts = tally(run ? run.outcomes.slice(0, responses) : [])
  const starting = run?.config.startingStock ?? 0
  // never below zero on screen; an oversell is reported by the verdict card
  const remaining = run ? Math.max(0, starting - counts.allocated * run.config.quantity) : 0
  const percent = starting > 0 ? (remaining / starting) * 100 : 0

  return (
    <Card label="Live run" className={styles.card}>
      <div className={styles.stock}>
        <div className={styles.header}>
          {phase === 'running' && <span className={styles.spinner} aria-hidden="true" />}
          <h2>{HEADINGS[phase]}</h2>
          <span className={styles.progress}>
            {run ? `${responses} / ${run.config.orders} responses · ${seconds(elapsedMs)}` : 'No run yet'}
          </span>
        </div>
        <div
          className={styles.track}
          role="meter"
          aria-label="Remaining stock"
          aria-valuemin={0}
          aria-valuemax={starting}
          aria-valuenow={remaining}
        >
          <div className={styles.fill} style={{ width: `${percent}%` }} />
        </div>
        <span className={styles.value} title="Remaining stock">
          {run ? `${remaining} / ${starting}` : '– / –'}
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
    </Card>
  )
}
