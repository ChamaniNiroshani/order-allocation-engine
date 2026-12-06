import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import type { MarkKind } from '../../components/icons'
import { finalStatus, shortId } from '../../api/domain'
import type { Checkout, SagaStatus, Transition } from '../../api/domain'
import { StepDiagram } from './StepDiagram'
import type { Phase } from './useCheckoutFlow'
import styles from './TimelineCard.module.css'

const STATUS_MARK: Record<SagaStatus, MarkKind> = {
  PENDING: 'clock',
  RESERVED: 'clock',
  PAID: 'clock',
  CONFIRMED: 'check',
  CANCELLED: 'cross',
  EXPIRED: 'cross',
  FAILED: 'bang',
}

type Tint = 'green' | 'amber' | 'red' | 'blue'

/** The icon of one timeline row depends on how that order ended (a 502 is a payment that timed out). */
function rowMark(checkout: Checkout, finished: boolean, last: boolean): [MarkKind, Tint] {
  if (!finished) return ['clock', 'blue']
  const end = finalStatus(checkout)
  if (end === 'CONFIRMED') return ['check', 'green']
  if (end === 'FAILED') return ['bang', 'amber']
  if (checkout.httpStatus === 502) return ['clock', last ? 'amber' : 'blue']
  return last ? ['cross', 'red'] : ['bang', 'amber']
}

function Rows({ checkout, transitions, finished }: { checkout: Checkout; transitions: Transition[]; finished: boolean }) {
  return (
    <ol className={styles.group} aria-label={`Order ${shortId(checkout.orderId)}`}>
      {transitions.map((transition, index) => {
        const [kind, tint] = rowMark(checkout, finished, index === transitions.length - 1)
        return (
          <li key={transition.to} className={styles.row}>
            <span className={`${styles.mark} ${styles[tint]}`}>
              <Mark kind={kind} />
            </span>
            <time className={`${styles.time} mono`}>{transition.time}</time>
            <div>
              <strong className={styles.states}>
                {transition.from} → {transition.to}
              </strong>
              <p className={styles.note}>{transition.note}</p>
            </div>
          </li>
        )
      })}
    </ol>
  )
}

interface Props {
  current: Checkout | null
  earlier: Checkout[]
  phase: Phase
  status: SagaStatus
  transitions: Transition[]
  /** The HTTP status the last "Retry with same key" got, if any. */
  retryStatus: number | null
}

export function TimelineCard({ current, earlier, phase, status, transitions, retryStatus }: Props) {
  // a retry answered before the saga finished gets 202; afterwards it gets the order's own code
  const inProgressReplay = phase === 'running' && retryStatus === 202
  const code = phase === 'done' && current ? current.httpStatus : inProgressReplay ? 202 : null
  const message =
    phase === 'done' && current ? current.message : inProgressReplay ? 'Accepted, still in progress' : 'Waiting for the response'

  return (
    <Card label="Order timeline" className={styles.card}>
      <h2 className={styles.title}>Order timeline</h2>

      <div className={styles.diagram}>
        <StepDiagram status={phase === 'idle' ? null : status} />
      </div>

      {phase !== 'idle' && (
        <div className={`${styles.status} ${styles[status]}`} role="status" title={message}>
          <span className={styles.statusName}>
            <Mark kind={STATUS_MARK[status]} size={26} />
            {status}
          </span>
          <span className={`${styles.code} mono`}>{code ?? '···'}</span>
          <span className={inProgressReplay ? styles.statusNote : styles.hidden}>{message}</span>
        </div>
      )}

      {phase === 'idle' && earlier.length === 0 && <p className={styles.empty}>No order yet. Fill in the form and check out.</p>}

      <div className={styles.timeline}>
        {current && transitions.length > 0 && <Rows checkout={current} transitions={transitions} finished={phase === 'done'} />}
        {earlier.slice(0, 2).map((checkout) => (
          <Rows key={checkout.orderId} checkout={checkout} transitions={checkout.transitions} finished />
        ))}
      </div>
    </Card>
  )
}
