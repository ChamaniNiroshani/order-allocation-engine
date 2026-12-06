import { ClockIcon } from './icons'
import { toneFor } from './status'
import styles from './StatusPill.module.css'

interface Props {
  status: number
  /** Text in the pill when it stands for a group, e.g. "5xx". */
  label?: string
}

export function StatusPill({ status, label }: Props) {
  const tone = toneFor(status)
  return (
    <span className={`${styles.pill} ${styles[tone]}`}>
      {tone === 'busy' && <ClockIcon />}
      {label ?? status}
    </span>
  )
}
