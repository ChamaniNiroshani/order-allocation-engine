import { expect, test } from '@playwright/test'
import type { Page } from '@playwright/test'

// Every test makes its own item, so it starts from a known stock whatever is already in the database.

/** Creates a 50-unit item with the form's button and waits until the form has selected it. */
async function openCheckoutWithNewItem(page: Page): Promise<string> {
  await page.goto('/#/checkout')
  const created = page.waitForResponse((r) => r.url().endsWith('/api/inventory') && r.request().method() === 'POST')
  await page.getByRole('button', { name: '+ New item (50 units)' }).click()
  const response = await created
  expect(response.status()).toBe(201)
  const { itemId } = (await response.json()) as { itemId: string }
  await expect(page.getByLabel('Item', { exact: true })).toHaveValue(itemId)
  return itemId
}

async function checkout(page: Page, outcome: 'Approve' | 'Decline') {
  await page.getByRole('spinbutton', { name: 'Quantity' }).fill('5')
  const outcomes = page.getByRole('radiogroup', { name: 'Payment outcome' })
  // the radio itself is invisible under its label, so a user clicks the text
  await outcomes.getByText(outcome, { exact: true }).click()
  await expect(outcomes.getByRole('radio', { name: outcome })).toBeChecked()
  await page.getByRole('button', { name: 'Checkout', exact: true }).click()
}

async function expectStock(page: Page, itemId: string, available: number) {
  const response = await page.request.get(`/api/inventory/${itemId}`)
  expect(response.status()).toBe(200)
  expect(await response.json()).toMatchObject({ quantityAvailable: available, quantityReserved: 0 })
}

test('an approved payment confirms the order and sells the stock', async ({ page }) => {
  const itemId = await openCheckoutWithNewItem(page)

  await checkout(page, 'Approve')

  const status = page.getByRole('region', { name: 'Order timeline' }).getByRole('status')
  await expect(status).toContainText('CONFIRMED')
  await expect(status).toContainText('201')
  await expect(page.getByRole('region', { name: 'Stock check' }).getByRole('status')).toHaveText('5 units sold, nothing left reserved')
  await expectStock(page, itemId, 45)
})

test('a declined payment cancels the order and releases the reservation', async ({ page }) => {
  const itemId = await openCheckoutWithNewItem(page)

  await checkout(page, 'Decline')

  const status = page.getByRole('region', { name: 'Order timeline' }).getByRole('status')
  await expect(status).toContainText('CANCELLED')
  await expect(status).toContainText('402')
  await expect(page.getByRole('region', { name: 'Stock check' }).getByRole('status')).toHaveText('Compensation released everything')
  await expectStock(page, itemId, 50)
})

test('retrying with the same Idempotency-Key returns the same order and sells once', async ({ page }) => {
  const itemId = await openCheckoutWithNewItem(page)
  const isCheckout = (url: string) => url.endsWith('/api/checkout')

  const first = page.waitForResponse((r) => isCheckout(r.url()))
  await checkout(page, 'Approve')
  const original = (await (await first).json()) as { orderId: string }
  await expect(page.getByRole('region', { name: 'Order timeline' }).getByRole('status')).toContainText('CONFIRMED')

  const second = page.waitForResponse((r) => isCheckout(r.url()))
  await page.getByRole('button', { name: 'Retry with same key' }).click()
  const replay = await second

  expect(replay.status()).toBe(201)
  expect(await replay.json()).toMatchObject({ orderId: original.orderId })
  await expect(page.getByRole('status').filter({ hasText: 'Same order returned' })).toBeVisible()
  await expectStock(page, itemId, 45)
})
