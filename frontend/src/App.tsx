import { useEffect, useState } from 'react'
import { AppShell } from './components/AppShell'
import { PAGES } from './pages'
import { CheckoutPage } from './pages/checkout/CheckoutPage'
import { ConcurrencyPage } from './pages/concurrency/ConcurrencyPage'
import { AboutPage } from './pages/about/AboutPage'
import { WarehousesPage } from './pages/warehouses/WarehousesPage'

// Preview states that mock data cannot reach on its own: ?mock=down or ?mock=oversell
const mockState = new URLSearchParams(window.location.search).get('mock')

function pageFromHash() {
  const path = window.location.hash.replace('#/', '')
  return PAGES.find((page) => page.path === path) ?? PAGES[0]
}

export default function App() {
  const [page, setPage] = useState(pageFromHash)
  const backendUp = mockState !== 'down'

  useEffect(() => {
    const onHashChange = () => setPage(pageFromHash())
    window.addEventListener('hashchange', onHashChange)
    return () => window.removeEventListener('hashchange', onHashChange)
  }, [])

  return (
    <AppShell current={page.path} backendUp={backendUp}>
      {page.path === 'concurrency' && <ConcurrencyPage backendUp={backendUp} forceOversell={mockState === 'oversell'} />}
      {page.path === 'checkout' && <CheckoutPage backendUp={backendUp} />}
      {page.path === 'warehouses' && <WarehousesPage backendUp={backendUp} />}
      {page.path === 'about' && <AboutPage />}
    </AppShell>
  )
}
