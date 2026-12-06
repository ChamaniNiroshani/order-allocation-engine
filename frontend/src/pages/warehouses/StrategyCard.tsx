import { Mark, PinIcon, RouteIcon, StarIcon, WarningIcon } from '../../components/icons'
import type { Plan, Strategy } from '../../mocks/warehouses'
import styles from './StrategyCard.module.css'

const DESCRIPTION: Record<Strategy, { allocated: string; rejected: string }> = {
  NEAREST: { allocated: 'One shipment from one warehouse.', rejected: 'No single warehouse has enough stock.' },
  FEFO: { allocated: 'Expires first, ships first.', rejected: 'Not enough usable stock.' },
  SPLIT: { allocated: 'Nearest first, then top up.', rejected: 'Not enough usable stock.' },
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
      Total distance: {plan.lines.length ? `${plan.distanceKm} km` : '–'}
    </p>
  )
}

export function StrategyCard({ plan, isTierDefault }: { plan: Plan; isTierDefault: boolean }) {
  const allocated = plan.lines.length > 0

  return (
    <section className={`${styles.card} ${styles[plan.strategy]}`} aria-label={`${plan.strategy} result`}>
      <header className={styles.header}>
        <h2>{plan.strategy}</h2>
        {isTierDefault && <span className={styles.default}>Tier default</span>}
      </header>
      <div className={styles.body}>
        <p className={`${styles.result} ${allocated ? styles.allocated : styles.rejected}`} title={allocated ? 'HTTP 201' : 'HTTP 409'}>
          {allocated ? <Mark kind="check" size={25} /> : <WarningIcon size={26} />}
          {allocated ? 'ALLOCATED' : 'REJECTED'}
        </p>
        <p className={styles.description}>{DESCRIPTION[plan.strategy][allocated ? 'allocated' : 'rejected']}</p>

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
                <tr key={line.batch.code}>
                  <td>{line.batch.warehouse}</td>
                  <td>{line.batch.code}</td>
                  <td>{line.batch.expiry}</td>
                  <td>{line.quantity}</td>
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
          </table>
        </div>

        <Summary plan={plan} />
        <p className={styles.explanation}>
          <Mark kind="info" size={18} />
          {plan.explanation}
        </p>
      </div>
    </section>
  )
}
