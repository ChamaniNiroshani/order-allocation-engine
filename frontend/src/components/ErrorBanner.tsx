import { describeError } from '../api/errors'
import { StatusPill } from './StatusPill'
import styles from './ErrorBanner.module.css'

interface Props {
  /** Anything a request threw. */
  error: unknown
}

/** A failed request: the HTTP status as a pill, what it means in plain English, and when to retry if the backend said. */
export function ErrorBanner({ error }: Props) {
  const view = describeError(error)
  return (
    <div className={styles.banner} role="alert">
      <StatusPill status={view.status ?? 0} label={view.status === null ? 'offline' : undefined} />
      <span>{view.message}</span>
      {view.retryAfterSeconds !== null && <span className={styles.retry}>Try again in {view.retryAfterSeconds} s.</span>}
    </div>
  )
}

/** Something worked but not as asked. */
export function NoticeBanner({ children }: { children: string }) {
  return (
    <div className={`${styles.banner} ${styles.notice}`} role="status">
      {children}
    </div>
  )
}
