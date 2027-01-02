import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests against the isolated stack (e2e/stack/stack.ps1 up): backend :8080 with its own MySQL in Docker
 * and Mailpit for e-mail. The Vite dev server is started here. One worker, in order: the backend's login and
 * signup limits are per IP and every browser here shares 127.0.0.1 (see e2e/support/auth.ts).
 */
export default defineConfig({
  testDir: './e2e/tests',
  testMatch: '**/*.e2e.ts',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  expect: { timeout: 10_000 },
  // On GitHub the errors also appear on the run's page.
  reporter: [['list'], ['html', { open: 'never' }], ...(process.env.GITHUB_ACTIONS ? [['github'] as const] : [])],
  use: {
    baseURL: 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    locale: 'en-GB',
    timezoneId: 'Europe/Istanbul',
    geolocation: { latitude: 41.0082, longitude: 28.9784 },
    permissions: ['geolocation'],
  },
  // Chromium is the default run (npm run e2e). Firefox and WebKit run the same specs (npm run e2e:firefox,
  // npm run e2e:webkit), each on a fresh stack: the specs change the seeded data (a signup, matches, a ban), so a
  // second browser on the same database would start from another state. WebKit here is Playwright's WebKit build,
  // not Safari: a real Safari check needs macOS or iOS.
  projects: [
    { name: 'chromium', use: { ...devices['Desktop Chrome'] } },
    { name: 'firefox', use: { ...devices['Desktop Firefox'] } },
    { name: 'webkit', use: { ...devices['Desktop Safari'] } },
  ],
  webServer: {
    command: 'npm run dev',
    url: 'http://localhost:3000',
    reuseExistingServer: true,
    timeout: 120_000,
    env: { VITE_API_BASE_URL: 'http://localhost:8080' },
  },
});
