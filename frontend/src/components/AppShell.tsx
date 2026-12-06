import type { ReactNode } from 'react'
import { USE_MOCKS } from '../api/client'
import type { Health } from '../api/useBackendHealth'
import { PAGES } from '../pages'
import type { PagePath } from '../pages'
import { BoltIcon, CartIcon, ExternalIcon, InfoIcon, LogoIcon, WarehouseIcon } from './icons'
import styles from './AppShell.module.css'

const NAV_ICONS = {
  concurrency: BoltIcon,
  checkout: CartIcon,
  warehouses: WarehouseIcon,
  about: InfoIcon,
}

const LABELS: Record<Health, string> = { checking: '…', up: 'UP', down: 'DOWN' }

interface Props {
  current: PagePath
  health: Health
  children: ReactNode
}

export function AppShell({ current, health, children }: Props) {
  return (
    <div className={styles.shell}>
      <aside className={styles.sidebar}>
        <div className={styles.product}>
          <span className={styles.logo}>
            <LogoIcon />
          </span>
          Order Allocation Engine
        </div>
        <nav className={styles.nav} aria-label="Pages">
          {PAGES.map((page) => {
            const Icon = NAV_ICONS[page.path]
            return (
              <a
                key={page.path}
                href={`#/${page.path}`}
                className={styles.link}
                aria-current={page.path === current ? 'page' : undefined}
              >
                <Icon />
                {page.label}
              </a>
            )
          })}
        </nav>
      </aside>

      <div className={styles.main}>
        <header className={styles.topbar}>
          {USE_MOCKS && <span className={styles.mockTag}>Mock data</span>}
          <span className={`${styles.health} ${styles[health]}`} role="status">
            <span className={styles.dot} aria-hidden="true" />
            Backend: {LABELS[health]}
          </span>
          <a className={styles.swagger} href="/swagger-ui.html" target="_blank" rel="noreferrer">
            Swagger <ExternalIcon size={16} />
          </a>
        </header>
        <main className={styles.content}>{children}</main>
      </div>
    </div>
  )
}
