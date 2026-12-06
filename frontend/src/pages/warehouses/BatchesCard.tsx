import { Card } from '../../components/Card'
import { WarehouseIcon } from '../../components/icons'
import { shortId } from '../../api/domain'
import type { Batch, Warehouse } from '../../api/domain'
import { warehouseColors } from './colors'
import styles from './BatchesCard.module.css'

const today = () => {
  const d = new Date()
  return [d.getFullYear(), d.getMonth() + 1, d.getDate()].map((n) => String(n).padStart(2, '0')).join('-')
}

interface Props {
  batches: Batch[]
  warehouses: Warehouse[]
  /** batch id to short name (b1, b2, ...) */
  batchNames: Map<string, string>
}

export function BatchesCard({ batches, warehouses, batchNames }: Props) {
  const colors = warehouseColors(warehouses)
  const now = today()
  const isExpired = (batch: Batch) => batch.expiry !== null && batch.expiry < now

  return (
    <Card label="Batches in stock" className={styles.card}>
      <h2 className={styles.title}>Batches in stock</h2>
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th>Warehouse</th>
              <th>Batch</th>
              <th>Expiry</th>
              <th>Available</th>
            </tr>
          </thead>
          <tbody>
            {batches.length === 0 && (
              <tr>
                <td colSpan={4} className={styles.empty}>
                  No batches for this SKU.
                </td>
              </tr>
            )}
            {batches.map((batch) => (
              <tr key={batch.id} className={isExpired(batch) ? styles.expired : undefined}>
                <td>
                  <span className={styles.warehouse}>
                    <span style={{ color: colors.get(batch.warehouseId), display: 'flex' }}>
                      <WarehouseIcon size={18} />
                    </span>
                    {warehouses.find((w) => w.id === batch.warehouseId)?.name ?? shortId(batch.warehouseId)}
                  </span>
                </td>
                <td className="mono" title={batch.id}>
                  {batchNames.get(batch.id) ?? shortId(batch.id)}
                </td>
                <td>
                  {batch.expiry ?? 'never expires'}
                  {isExpired(batch) && <span className={styles.unusable}>expired</span>}
                </td>
                <td>{batch.available}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  )
}
