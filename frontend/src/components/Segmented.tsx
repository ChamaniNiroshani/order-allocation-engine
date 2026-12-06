import type { ReactNode } from 'react'
import styles from './Segmented.module.css'

interface Props<T extends string> {
  name: string
  label: string
  options: readonly { value: T; label: string }[]
  value: T
  disabled: boolean
  className?: string
  /** Shown next to the label, e.g. an info tooltip. */
  extra?: ReactNode
  onChange: (value: T) => void
}

export function Segmented<T extends string>(props: Props<T>) {
  const { name, label, options, value, disabled, className = '', extra, onChange } = props
  const labelId = `${name}-label`

  return (
    <div className={`${styles.group} ${className}`}>
      <div className={styles.labelRow}>
        <span className={styles.label} id={labelId}>
          {label}
        </span>
        {extra}
      </div>
      <div className={styles.segmented} role="radiogroup" aria-labelledby={labelId}>
        {options.map((option) => (
          <label key={option.value} className={styles.segment}>
            <input
              type="radio"
              name={name}
              value={option.value}
              checked={value === option.value}
              disabled={disabled}
              onChange={() => onChange(option.value)}
            />
            <span>{option.label}</span>
          </label>
        ))}
      </div>
    </div>
  )
}
