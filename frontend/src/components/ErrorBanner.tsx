import { RateLimitedError } from '../api/client'
import { describeError } from '../api/errors'
import { useRetryCountdown } from '../api/useRetryCountdown'
import { StatusPill } from './StatusPill'
import styles from './ErrorBanner.module.css'

interface Props {
  /** Anything a request threw. */
  error: unknown
}

/** A failed request: the HTTP status as a pill, what it means in plain English, and when to retry if the backend said. */
export function ErrorBanner({ error }: Props) {
  const view = describeError(error)
  const waitSeconds = useRetryCountdown(error)

  if (error instanceof RateLimitedError) {
    return (
      <div className={styles.banner} role="alert">
        <StatusPill status={429} />
        {/* the countdown is hidden from screen readers, which would otherwise announce every second */}
        <span aria-hidden="true">{waitSeconds > 0 ? `Too many requests - try again in ${waitSeconds}s` : 'You can try again now.'}</span>
        <span className={styles.srOnly}>{waitSeconds > 0 ? `Too many requests - try again in ${error.retryAfterSeconds}s` : 'You can try again now.'}</span>
      </div>
    )
  }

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
