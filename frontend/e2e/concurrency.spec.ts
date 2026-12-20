import { expect, test } from '@playwright/test'

// Three real runs, one per locking strategy. The backend allows 5 runs a minute (demo-heavy), so this file must stay
// the only one that starts runs.
test('no locking strategy oversells when 200 orders compete for 100 units', async ({ page }) => {
  test.setTimeout(150_000) // a run is one request that the backend may take up to 60 s to answer

  await page.goto('/#/concurrency')
  const strategies = page.getByRole('radiogroup', { name: 'Locking strategy' })
  const runs = page.getByRole('region', { name: 'Last 5 runs' })

  for (const strategy of ['Pessimistic', 'Optimistic', 'Atomic update']) {
    await strategies.getByText(strategy, { exact: true }).click()
    await expect(strategies.getByRole('radio', { name: strategy })).toBeChecked()

    const answered = page.waitForResponse((r) => r.url().endsWith('/api/demo/concurrency-runs'), { timeout: 70_000 })
    await page.getByRole('button', { name: 'Create item & fire' }).click()
    expect((await answered).status(), `${strategy} run (429 = wait a minute and run again)`).toBe(200)

    await expect(page.getByRole('status').filter({ hasText: `strategy: ${strategy}` })).toContainText('Oversell: 0')

    // columns: Strategy, Orders, Allocated, Rejected, Contention, Oversell, Time
    const cells = runs.getByRole('row').filter({ has: page.getByRole('cell', { name: strategy, exact: true }) }).getByRole('cell')
    await expect(cells.nth(1)).toHaveText('200')
    await expect(cells.nth(5)).toHaveText('0')
    // OPTIMISTIC may give up on some orders (503), so only the locking strategies that always answer sell out exactly
    if (strategy !== 'Optimistic') {
      await expect(cells.nth(2)).toHaveText('100')
      await expect(cells.nth(3)).toHaveText('100')
    }
  }
})
