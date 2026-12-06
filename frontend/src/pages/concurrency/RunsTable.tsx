import { Card } from '../../components/Card'
import type { RunSummary } from '../../api/domain'
import { seconds, strategyLabel } from './strategies'
import styles from './RunsTable.module.css'

const COLUMNS = [
  { title: 'Strategy', width: '20.6%' },
  { title: 'Orders', width: '12.2%' },
  { title: 'Allocated', width: '13.7%' },
  { title: 'Rejected', width: '13.7%' },
  { title: 'Contention', width: '16.4%' },
  { title: 'Oversell', width: '13%' },
  { title: 'Time', width: '10.4%' },
]

export function RunsTable({ runs }: { runs: RunSummary[] }) {
  return (
    <Card label="Last 5 runs" className={styles.card}>
      <h2 className={styles.title}>Last 5 runs</h2>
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
            {runs.length === 0 && (
              <tr>
                <td colSpan={COLUMNS.length} className={styles.empty}>
                  No runs yet.
                </td>
              </tr>
            )}
            {runs.map((run) => (
              <tr key={run.id}>
                <td>
                  <span className={`${styles.chip} ${styles[run.config.strategy]}`}>
                    {strategyLabel(run.config.strategy)}
                  </span>
                </td>
                <td>{run.config.orders}</td>
                <td>{run.allocated}</td>
                <td>{run.rejected}</td>
                <td>{run.contention}</td>
                <td>
                  <span className={`${styles.oversell} ${run.oversell === 0 ? styles.safe : styles.oversold}`}>
                    {run.oversell}
                  </span>
                </td>
                <td>{seconds(run.durationMs)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </Card>
  )
}
