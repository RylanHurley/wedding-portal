// The planner and couples, each with their own browser window, and the inbox their codes arrive in.

import { type Browser, expect, type Page, test as base } from "@playwright/test";

/** Every page fails its test if the browser blocks something or a script breaks. */
async function openWindow(browser: Browser, use: object, broken: string[]): Promise<Page> {
  const page = await (await browser.newContext(use)).newPage();
  page.on("pageerror", (error) => broken.push(error.message));
  page.on("console", (line) => {
    if (/Content Security Policy|Refused to/i.test(line.text())) broken.push(line.text());
  });
  return page;
}

export const test = base.extend<{ planner: Page; phone: () => Promise<Page> }>({
  phone: async ({ browser, contextOptions, baseURL, viewport, userAgent, hasTouch, isMobile, deviceScaleFactor }, use) => {
    const broken: string[] = [];
    const pages: Page[] = [];
    const options = { ...contextOptions, baseURL, viewport, userAgent, hasTouch, isMobile, deviceScaleFactor };
    await use(async () => {
      const page = await openWindow(browser, options, broken);
      pages.push(page);
      return page;
    });
    await Promise.all(pages.map((page) => page.context().close()));
    expect(broken).toEqual([]);
  },
  planner: async ({ phone }, use) => {
    const page = await phone();
    await page.goto("/dev-login/Planner");
    await use(page);
  },
});

export { expect };

let made = 0;

/** A name nothing else in this run has. */
export const unique = (name: string) => `${name} ${Date.now().toString(36)}${process.pid}${made++}`;

/** Adds a wedding and stays on its page. Returns its join code. */
export async function addWedding(planner: Page, name: string): Promise<string> {
  await planner.goto("/planner");
  await planner.getByLabel("Names").fill(name);
  await planner.getByRole("button", { name: "Add wedding" }).click();
  await expect(planner.getByRole("heading", { level: 1, name })).toBeVisible();
  return planner.locator("p.code").innerText();
}

/** Makes an account with a wedding code and the code from an email, and opens the envelope. Returns the address. */
export async function join(couple: Page, code: string, name: string): Promise<string> {
  const email = `${unique(name).replaceAll(" ", ".").toLowerCase()}@example.com`;
  await couple.goto("/join");
  await couple.getByLabel("Code").fill(code.toLowerCase());
  await couple.getByRole("button", { name: "Continue" }).click();
  await couple.getByLabel("Your name").fill(name);
  await couple.getByLabel("Email").fill(email);
  await couple.getByRole("button", { name: "Email me a code" }).click();
  await typeEmailedCode(couple, email);
  await couple.getByRole("button", { name: "Open your invitation" }).click();
  return email;
}

export async function typeEmailedCode(couple: Page, email: string): Promise<void> {
  await expect(couple.getByRole("heading", { name: "Check your email" })).toBeVisible();
  let code = "";
  await expect(async () => {
    const inbox = await (await couple.request.get("/dev-login/mail")).text();
    code = inbox.split("\nTo: ").find((mail) => mail.startsWith(email))?.match(/\b\d{6}\b/)?.[0] ?? "";
    expect(code).not.toBe("");
  }).toPass();
  await couple.getByLabel("6-digit code").fill(code);
  await couple.getByRole("button", { name: "Continue" }).click();
}
