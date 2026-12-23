import { defineConfig } from '@playwright/test'

/** Runs the built dashboard on the real server with an empty database. Build both before: npm run build */
export default defineConfig({
  testDir: 'e2e',
  workers: 1,
  use: {
    baseURL: 'http://localhost:4399',
    launchOptions: process.env.CHROMIUM ? { executablePath: process.env.CHROMIUM } : {},
  },
  webServer: {
    command: 'node e2e/server.mjs',
    url: 'http://localhost:4399/v1/health',
    reuseExistingServer: false,
  },
})
