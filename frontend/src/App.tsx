import { useEffect, useState } from 'react'
import { useBackendHealth } from './api/useBackendHealth'
import { AppShell } from './components/AppShell'
import { PAGES } from './pages'
import { CheckoutPage } from './pages/checkout/CheckoutPage'
import { ConcurrencyPage } from './pages/concurrency/ConcurrencyPage'
import { AboutPage } from './pages/about/AboutPage'
import { WarehousesPage } from './pages/warehouses/WarehousesPage'

function pageFromHash() {
  const path = window.location.hash.replace('#/', '')
  return PAGES.find((page) => page.path === path) ?? PAGES[0]
}

export default function App() {
  const [page, setPage] = useState(pageFromHash)
  const health = useBackendHealth()
  const backendUp = health !== 'down' // while it is still being checked, do not lock the forms

  useEffect(() => {
    const onHashChange = () => setPage(pageFromHash())
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  return (
    <AppShell current={page.path} health={health}>
      {page.path === 'concurrency' && <ConcurrencyPage backendUp={backendUp} />}
      {page.path === 'checkout' && <CheckoutPage backendUp={backendUp} />}
      {page.path === 'warehouses' && <WarehousesPage backendUp={backendUp} />}
      {page.path === 'about' && <AboutPage />}
    </AppShell>
  )
}
