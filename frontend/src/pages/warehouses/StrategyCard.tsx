import { Mark, PinIcon, RouteIcon, StarIcon, WarningIcon } from '../../components/icons'
import type { Plan, Strategy } from '../../api/domain'
import { compactDate } from './labels'
import styles from './StrategyCard.module.css'

const DESCRIPTION: Record<Strategy, { allocated: string; rejected: string }> = {
  NEAREST: { allocated: 'One shipment from one warehouse.', rejected: 'No single warehouse has enough stock.' },
  FEFO: { allocated: 'Expires first, ships first.', rejected: 'Not enough usable stock.' },
  SPLIT: { allocated: 'Nearest first, then top up.', rejected: 'Not enough usable stock.' },
}

const IDLE: Record<Strategy, string> = {
  NEAREST: 'The closest warehouse that can supply all of it.',
  FEFO: 'Earliest expiry first, across warehouses.',
  SPLIT: 'Nearest warehouses first, topping up from the next.',
}

function Summary({ plan }: { plan: Plan }) {
  if (plan.strategy === 'FEFO') {
    return (
      <p className={styles.summary}>
        <span className={styles.star}>
          <StarIcon />
        </span>
        Earliest expiry first
      </p>
    )
  }
  return (
    <p className={styles.summary}>
      {plan.strategy === 'NEAREST' ? <PinIcon /> : <RouteIcon />}
      Total distance: {plan.allocated ? `${plan.distanceKm} km` : '–'}
    </p>
  )
}

interface Props {
  strategy: Strategy
  /** null: not compared yet */
  plan: Plan | null
  /** batch id to short name (b1, b2, ...) */
  batchNames: Map<string, string>
}

export function StrategyCard({ strategy, plan, batchNames }: Props) {
  const allocated = plan?.allocated ?? false

  return (
    <section className={`${styles.card} ${styles[strategy]}`} aria-label={`${strategy} result`}>
      <header className={styles.header}>
        <h2>{strategy}</h2>
        {plan?.isTierDefault && <span className={styles.default}>Tier default</span>}
      </header>
      {plan === null ? (
        <div className={styles.body}>
          <p className={styles.description}>{IDLE[strategy]}</p>
          <p className={styles.idle}>Press “Compare strategies” to ask the backend.</p>
        </div>
      ) : (
        <div className={styles.body}>
          <p className={`${styles.result} ${allocated ? styles.allocated : styles.rejected}`} title={allocated ? 'HTTP 201' : 'HTTP 409'}>
            {allocated ? <Mark kind="check" size={25} /> : <WarningIcon size={26} />}
            {allocated ? 'ALLOCATED' : 'REJECTED'}
          </p>
          <p className={styles.description}>{DESCRIPTION[strategy][allocated ? 'allocated' : 'rejected']}</p>

          <div className={styles.tableBox}>
            <table className={styles.table}>
              <thead>
                <tr>
                  <th>Warehouse</th>
                  <th>Batch</th>
                  <th>Expiry</th>
                  <th>Qty</th>
                </tr>
              </thead>
              <tbody>
                {plan.lines.map((line) => (
                  <tr key={line.batchId}>
                    <td>{line.warehouseName}</td>
                    <td className="mono" title={line.batchId}>
                      {batchNames.get(line.batchId) ?? line.batchId.slice(-4)}
                    </td>
                    <td title={line.expiry ?? undefined}>{line.expiry ? compactDate(line.expiry) : 'never'}</td>
                    <td className={styles.qty}>{line.quantity}</td>
                  </tr>
                ))}
                {!allocated && (
                  <tr>
                    <td colSpan={4} className={styles.empty}>
                      Nothing allocated
                    </td>
                  </tr>
                )}
              </tbody>
              {allocated && (
                <tfoot>
                  <tr>
                    <td colSpan={3}>Total</td>
                    <td className={styles.qty}>{plan.lines.reduce((sum, line) => sum + line.quantity, 0)}</td>
                  </tr>
                </tfoot>
              )}
            </table>
          </div>

          <Summary plan={plan} />
          <p className={styles.explanation}>
            <Mark kind="info" size={18} />
            {plan.explanation}
          </p>
        </div>
      )}
    </section>
  )
}
