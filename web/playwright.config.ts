import { defineConfig, devices } from "@playwright/test";

/** Needs the real backend with MOCK_PAYMENTS_ENABLED=true and the admin account below, and a built web app. */
export default defineConfig({
  testDir: "e2e",
  timeout: 60_000,
  expect: { timeout: 15_000 },
  fullyParallel: true,
  workers: 2,
  forbidOnly: Boolean(process.env.CI),
  reporter: process.env.CI ? [["list"], ["html", { open: "never" }]] : "list",
  use: {
    ...devices["Desktop Chrome"],
    baseURL: "http://localhost:3000",
    actionTimeout: 15_000,
    trace: "retain-on-failure",
    launchOptions: { executablePath: process.env.CHROMIUM_PATH },
  },
  webServer: {
    command: "npm start",
    url: "http://localhost:3000/sign-in",
    reuseExistingServer: !process.env.CI,
    env: { BACKEND_URL: process.env.BACKEND_URL ?? "http://localhost:8080" },
  },
});
