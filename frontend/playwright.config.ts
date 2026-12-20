import { defineConfig, devices } from '@playwright/test'

// End-to-end tests against a RUNNING stack: browser -> nginx -> backend -> PostgreSQL. Nothing is started or mocked here:
// `docker compose --profile app up -d --build` first (README, "Testing").
export default defineConfig({
  testDir: './e2e',
  // One at a time: behind nginx every browser shares one rate-limit bucket, and the demo data is shared too.
  workers: 1,
  // No retries: a retry would spend more of the 5 concurrency runs per minute, and would hide a flaky test.
  retries: 0,
  forbidOnly: !!process.env.CI,
  timeout: 60_000,
  expect: { timeout: 15_000 },
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8088',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
})
