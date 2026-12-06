import { Card } from '../../components/Card'
import { Mark } from '../../components/icons'
import type { MarkKind } from '../../components/icons'
import { finalStatus } from '../../mocks/checkout'
import type { MockCheckout, SagaStatus, Transition } from '../../mocks/checkout'
import { StepDiagram } from './StepDiagram'
import type { Phase, Retry } from './useMockCheckout'
import styles from './TimelineCard.module.css'

const STATUS_MARK: Record<SagaStatus, MarkKind> = {
  PENDING: 'clock',
  RESERVED: 'clock',
  PAID: 'clock',
  CONFIRMED: 'check',
  CANCELLED: 'cross',
  FAILED: 'bang',
}

type Tint = 'green' | 'amber' | 'red' | 'blue'

/** The icon of one timeline row depends on how that order ended. */
function rowMark(checkout: MockCheckout, finished: boolean, last: boolean): [MarkKind, Tint] {
  if (!finished) return ['clock', 'blue']
  const end = finalStatus(checkout)
  if (end === 'CONFIRMED') return ['check', 'green']
  if (end === 'FAILED') return ['bang', 'amber']
  if (checkout.outcome === 'timeout') return ['clock', last ? 'amber' : 'blue']
  return last ? ['cross', 'red'] : ['bang', 'amber']
}

function Rows({ checkout, transitions, finished }: { checkout: MockCheckout; transitions: Transition[]; finished: boolean }) {
  return (
    <ol className={styles.group} aria-label={`Order ${checkout.orderId}`}>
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
  current: MockCheckout
  earlier: MockCheckout[]
  phase: Phase
  status: SagaStatus
  transitions: Transition[]
  retry: Retry
}

export function TimelineCard({ current, earlier, phase, status, transitions, retry }: Props) {
  // a retry answered before the saga finished gets 202; afterwards it gets the order's own code
  const inProgressReplay = phase === 'running' && retry === 'replayed'
  const code = phase === 'done' ? current.httpStatus : inProgressReplay ? 202 : null
  const message = phase === 'done' ? current.message : inProgressReplay ? 'Accepted, still in progress' : 'Waiting for the response'

  return (
    <Card label="Order timeline" className={styles.card}>
      <h2 className={styles.title}>Order timeline</h2>

      <div className={styles.diagram}>
        <StepDiagram status={status} />
      </div>

      <div className={`${styles.status} ${styles[status]}`} role="status" title={message}>
        <span className={styles.statusName}>
          <Mark kind={STATUS_MARK[status]} size={26} />
          {status}
        </span>
        <span className={`${styles.code} mono`}>{code ?? '···'}</span>
        <span className={inProgressReplay ? styles.statusNote : styles.hidden}>{message}</span>
      </div>

      <div className={styles.timeline}>
        {transitions.length > 0 && <Rows checkout={current} transitions={transitions} finished={phase === 'done'} />}
        {earlier.slice(0, 2).map((checkout) => (
          <Rows key={checkout.orderId} checkout={checkout} transitions={checkout.transitions} finished />
        ))}
      </div>
    </Card>
  )
}
