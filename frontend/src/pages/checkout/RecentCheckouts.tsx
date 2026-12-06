import { Card } from '../../components/Card'
import { finalStatus, OUTCOMES, shortId } from '../../api/domain'
import type { Checkout } from '../../api/domain'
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

interface Props {
  checkouts: Checkout[]
  /** The order whose timeline is shown. */
  selectedId: string | null
  onSelect: (orderId: string) => void
}

export function RecentCheckouts({ checkouts, selectedId, onSelect }: Props) {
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
            {checkouts.length === 0 && (
              <tr>
                <td colSpan={COLUMNS.length} className={styles.empty}>
                  No checkouts yet.
                </td>
              </tr>
            )}
            {checkouts.map((checkout) => {
              const status = finalStatus(checkout)
              return (
                <tr
                  key={checkout.orderId}
                  className={`${styles.pick} ${checkout.orderId === selectedId ? styles.selected : ''}`}
                  tabIndex={0}
                  aria-selected={checkout.orderId === selectedId}
                  title="Show this order's timeline"
                  onClick={() => onSelect(checkout.orderId)}
                  onKeyDown={(event) => {
                    if (event.key === 'Enter' || event.key === ' ') {
                      event.preventDefault()
                      onSelect(checkout.orderId)
                    }
                  }}
                >
                  <td className="mono" title={checkout.orderId}>
                    {shortId(checkout.orderId)}
                  </td>
                  <td className="mono" title={checkout.itemId}>
                    {shortId(checkout.itemId)}
                  </td>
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
