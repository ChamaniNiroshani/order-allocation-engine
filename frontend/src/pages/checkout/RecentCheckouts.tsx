import { Card } from '../../components/Card'
import { finalStatus, OUTCOMES } from '../../mocks/checkout'
import type { MockCheckout } from '../../mocks/checkout'
import styles from './RecentCheckouts.module.css'

const COLUMNS = [
  { title: 'Order ID', width: '18.4%' },
  { title: 'Item', width: '15.5%' },
  { title: 'Qty', width: '7.2%' },
  { title: 'Payment outcome', width: '17.2%' },
  { title: 'Final status', width: '14.7%' },
  { title: 'HTTP code', width: '13.5%' },
  { title: 'Time', width: '13.5%' },
]

export function RecentCheckouts({ checkouts }: { checkouts: MockCheckout[] }) {
  return (
    <Card label="Recent checkouts" className={styles.card}>
      <h2 className={styles.title}>Recent checkouts</h2>
      <div className={styles.scroll}>
        <table className={styles.table}>
          <colgroup>
            {COLUMNS.map((column) => (
              <col key={column.title} style={{ width: column.width }} />
            ))}
          </colgroup>
          <thead>
            <tr>
              {COLUMNS.map((column) => (
                <th key={column.title}>{column.title}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {checkouts.map((checkout) => {
              const status = finalStatus(checkout)
              return (
                <tr key={checkout.orderId}>
                  <td className="mono">{checkout.orderId}</td>
                  <td className="mono">{checkout.itemCode}</td>
                  <td className="mono">{checkout.quantity}</td>
                  <td>
                    <span className={`${styles.chip} ${styles[checkout.outcome]} mono`}>
                      {OUTCOMES.find((o) => o.value === checkout.outcome)!.label}
                    </span>
                  </td>
                  <td>
                    <span className={`${styles.chip} ${styles[status]} mono`}>{status}</span>
                  </td>
                  <td className="mono">{checkout.httpStatus}</td>
                  {/* when the order was created, to the second */}
                  <td className="mono">{checkout.transitions[0].time.slice(0, 8)}</td>
                </tr>
              )
            })}
          </tbody>
        </table>
      </div>
    </Card>
  )
}
