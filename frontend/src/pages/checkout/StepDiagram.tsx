import { CheckIcon } from '../../components/icons'
import type { SagaStatus } from '../../mocks/checkout'
import styles from './StepDiagram.module.css'

type StepState = 'waiting' | 'active' | 'done' | 'stopped'

const STEPS = ['Reserve', 'Charge', 'Confirm']

const STATES: Record<SagaStatus, StepState[]> = {
  PENDING: ['active', 'waiting', 'waiting'],
  RESERVED: ['done', 'active', 'waiting'],
  PAID: ['done', 'done', 'active'],
  CONFIRMED: ['done', 'done', 'done'],
  CANCELLED: ['done', 'stopped', 'waiting'],
  FAILED: ['stopped', 'waiting', 'waiting'],
}

const STATE_TEXT: Record<StepState, string> = { waiting: 'not reached', active: 'in progress', done: 'done', stopped: 'failed' }

export function StepDiagram({ status }: { status: SagaStatus }) {
  const states = STATES[status]

  return (
    <div className={styles.diagram}>
      <ol className={styles.steps}>
        {STEPS.map((step, index) => {
          const confirmed = index === 2 && states[index] === 'done'
          return (
            <li key={step} className={`${styles.step} ${styles[states[index]]} ${confirmed ? styles.confirmed : ''}`}>
              <span className={styles.node}>{confirmed ? <CheckIcon size={18} /> : index + 1}</span>
              <span className={styles.name}>{step}</span>
              <span className={styles.hidden}>{STATE_TEXT[states[index]]}</span>
            </li>
          )
        })}
      </ol>
      {/* the space is always reserved, so the card does not jump when the arrow appears */}
      <div className={styles.undoArea}>
        {status === 'CANCELLED' && (
          <>
            <svg className={styles.curve} viewBox="0 0 100 20" preserveAspectRatio="none" aria-hidden="true">
              <path d="M100 0C100 17 88 18 50 18S0 17 0 2" fill="none" stroke="currentColor" strokeWidth="1.5" vectorEffect="non-scaling-stroke" />
            </svg>
            <span className={styles.head} aria-hidden="true" />
            <span className={styles.undoText}>Undo: release reservation</span>
          </>
        )}
      </div>
    </div>
  )
}
