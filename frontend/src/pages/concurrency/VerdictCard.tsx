import { CheckBadgeIcon, WarningIcon } from '../../components/icons'
import type { RunSummary } from '../../mocks/concurrency'
import { seconds, strategyLabel } from './strategies'
import styles from './VerdictCard.module.css'

export function VerdictCard({ summary }: { summary: RunSummary }) {
  const { config, oversell } = summary
  const safe = oversell === 0

  return (
    <section className={`${styles.verdict} ${safe ? styles.safe : styles.oversold}`} role={safe ? 'status' : 'alert'}>
      <span className={styles.icon}>{safe ? <CheckBadgeIcon /> : <WarningIcon size={40} />}</span>
      <div>
        <h2 className={styles.headline}>Oversell: {oversell}</h2>
        <p className={styles.detail}>
          Allocated {summary.allocated * config.quantity} units of {config.startingStock} · {summary.rejected} rejected
          {summary.contention > 0 && ` · ${summary.contention} contention`} · {summary.error} errors ·{' '}
          {seconds(summary.durationMs)} · strategy: {strategyLabel(config.strategy)}
        </p>
        {!safe && <p className={styles.detail}>More units were allocated than were in stock. This is a correctness bug.</p>}
      </div>
    </section>
  )
}
