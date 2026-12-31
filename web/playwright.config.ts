import { defineConfig, devices } from "@playwright/test";

// Real browsers against the local copy with made-up people. CI adds WebKit, the engine in every iPhone browser.
const port = 8099;
const inCi = Boolean(process.env.CI);
const chrome = inCi ? {} : { channel: "chrome" };

export default defineConfig({
  testDir: "e2e",
  fullyParallel: true,
  forbidOnly: inCi,
  workers: 4,
  // The first page a brand-new CI machine opens can take longer than the usual 5 seconds.
  expect: { timeout: inCi ? 15_000 : 5_000 },
  reporter: inCi ? [["list"], ["github"]] : "list",
  use: { baseURL: `http://localhost:${port}`, trace: "retain-on-failure" },
  projects: [
    { name: "laptop", use: { ...devices["Desktop Chrome"], ...chrome } },
    { name: "android", use: { ...devices["Pixel 7"], ...chrome } },
    ...(inCi
      ? [
          { name: "iphone", use: devices["iPhone 15"] },
          { name: "ipad", use: devices["iPad (gen 11)"] },
          { name: "ipad sideways", use: devices["iPad (gen 11) landscape"] },
        ]
      : []),
  ],
  webServer: {
    command: "uv run --frozen python -m localdev",
    cwd: "../server",
    url: `http://localhost:${port}/dev-login`,
    env: { PORT: String(port) },
    reuseExistingServer: !inCi,
    timeout: 120_000,
  },
});
