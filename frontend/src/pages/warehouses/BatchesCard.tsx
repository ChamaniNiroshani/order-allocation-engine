import { Card } from '../../components/Card'
import { WarehouseIcon } from '../../components/icons'
import { isUsable } from '../../mocks/warehouses'
import type { Batch } from '../../mocks/warehouses'
import { WAREHOUSE_COLOR } from './colors'
import styles from './BatchesCard.module.css'

export function BatchesCard({ batches }: { batches: Batch[] }) {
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
            {batches.map((batch) => (
              <tr key={batch.code}>
                <td>
                  <span className={styles.warehouse}>
                    <span style={{ color: WAREHOUSE_COLOR[batch.warehouse], display: 'flex' }}>
                      <WarehouseIcon size={18} />
                    </span>
                    {batch.warehouse}
                  </span>
                </td>
                <td>{batch.code}</td>
                <td>
                  {batch.expiry}
                  {!isUsable(batch) && <span className={styles.unusable}>not shippable</span>}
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
