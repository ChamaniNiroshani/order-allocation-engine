import { WarningIcon } from './icons'
import styles from './UnreachableBanner.module.css'

export function UnreachableBanner() {
  return (
    <div className={styles.banner} role="alert">
      <span className={styles.icon}>
        <WarningIcon />
      </span>
      <div>
        <strong className={styles.title}>Backend is not reachable</strong>
        <p>Please check the server and try again later.</p>
      </div>
    </div>
  )
}
