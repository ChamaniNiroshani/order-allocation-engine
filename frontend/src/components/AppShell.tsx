import type { ReactNode } from 'react'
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

interface Props {
  current: PagePath
  backendUp: boolean
  children: ReactNode
}

export function AppShell({ current, backendUp, children }: Props) {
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
          <span className={`${styles.health} ${backendUp ? styles.up : styles.down}`} role="status">
            <span className={styles.dot} aria-hidden="true" />
            Backend: {backendUp ? 'UP' : 'DOWN'}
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
