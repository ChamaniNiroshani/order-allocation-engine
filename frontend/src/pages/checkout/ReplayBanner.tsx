import { Mark } from '../../components/icons'
import styles from './ReplayBanner.module.css'

export function ReplayBanner({ idempotencyKey }: { idempotencyKey: string }) {
  return (
    <div className={styles.banner} role="status">
      <span className={styles.icon}>
        <Mark kind="check" size={20} />
      </span>
      <strong>Same order returned — not charged twice</strong>
      <span className={styles.key}>(Idempotency key: {idempotencyKey})</span>
    </div>
  )
}
