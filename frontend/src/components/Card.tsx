import type { ReactNode } from 'react'
import styles from './Card.module.css'

interface Props {
  label: string
  className?: string
  children: ReactNode
}

export function Card({ label, className = '', children }: Props) {
  return (
    <section className={`${styles.card} ${className}`} aria-label={label}>
      {children}
    </section>
  )
}
