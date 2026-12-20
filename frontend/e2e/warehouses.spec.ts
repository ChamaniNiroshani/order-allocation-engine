import { expect, test } from '@playwright/test'
import type { APIRequestContext } from '@playwright/test'

async function stockByBatch(request: APIRequestContext) {
  const response = await request.get('/api/batches')
  expect(response.status()).toBe(200)
  const batches = (await response.json()) as { id: string; qtyAvailable: number }[]
  return batches.map(({ id, qtyAvailable }) => ({ id, qtyAvailable })).sort((a, b) => a.id.localeCompare(b.id))
}

// Puts the warehouses and batches back to the seed (and deletes all fulfilment orders).
test.beforeEach(async ({ request }) => {
  expect((await request.post('/api/demo/reset')).status()).toBe(200)
})

// The page asks each strategy on freshly reset data and resets once more at the end. So this shows that the stock ends
// where it began, not that the comparison only reads.
test('warehouse stock is restored after comparing strategies', async ({ page, request }) => {
  await page.goto('/#/warehouses')

  // the default order: 60 units of MILK-1L; the table is the header and the SKU's 5 batches
  const rows = page.getByRole('region', { name: 'Batches in stock' }).getByRole('row')
  await expect(rows).toHaveCount(6)
  const rowsBefore = await rows.allInnerTexts()
  const stockBefore = await stockByBatch(request)

  const compare = page.getByRole('button', { name: 'Compare strategies' })
  await compare.click()

  for (const strategy of ['NEAREST', 'FEFO', 'SPLIT']) {
    const result = page.getByRole('region', { name: `${strategy} result` })
    await expect(result).toContainText('ALLOCATED')
    await expect(result.getByRole('row', { name: /^Total/ })).toContainText('60')
  }
  await expect(compare).toBeEnabled()

  await expect(rows).toHaveText(rowsBefore, { useInnerText: true })
  expect(await stockByBatch(request)).toEqual(stockBefore)
})
