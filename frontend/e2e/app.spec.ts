import { expect, test } from '@playwright/test'

test('every page opens from the navigation and the backend is up', async ({ page }) => {
  await page.goto('/')

  await expect(page.getByRole('status').filter({ hasText: 'Backend:' })).toHaveText('Backend: UP')

  const navigation = page.getByRole('navigation', { name: 'Pages' })
  const pages = [
    { link: 'Checkout saga', heading: 'Checkout saga' },
    { link: 'Warehouses', heading: 'Warehouse strategies' },
    { link: 'About', heading: 'Order Allocation Engine' },
    { link: 'Concurrency', heading: 'Concurrency demo' },
  ]
  for (const { link, heading } of pages) {
    await navigation.getByRole('link', { name: link }).click()
    await expect(page.getByRole('heading', { level: 1, name: heading })).toBeVisible()
    await expect(navigation.getByRole('link', { name: link })).toHaveAttribute('aria-current', 'page')
  }
})
