import { readFile } from "node:fs/promises";
import { addWedding, expect, join, test, typeEmailedCode, unique } from "./people.ts";

const PNG = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNocPj/HwAGAAL/VBqJ4gAAAABJRU5ErkJggg==",
  "base64",
);

test("a couple joins, ticks a to-do and agrees, and the planner sees it", async ({ planner, phone }) => {
  const name = unique("Ava & Noah");
  const code = await addWedding(planner, name);
  const todo = planner.locator("#todo");
  await todo.getByLabel("New to-do").fill("Send the guest list");
  await todo.getByLabel("Who does it").last().selectOption("The couple");
  await todo.getByRole("button", { name: "Add", exact: true }).click();
  await expect(todo.getByLabel("New to-do")).toHaveValue("");

  await planner.getByLabel("New document").fill("Agreement");
  await planner.getByRole("button", { name: "Create" }).click();
  await planner.getByRole("textbox", { name: "Agreement" }).fill("We will plan your day.");
  await planner.getByRole("button", { name: "Publish" }).click();
  await expect(planner.getByRole("status")).toHaveText("Published.");
  await planner.getByLabel("Who can see it once it's published").selectOption("The couple");
  await planner.getByLabel("Ask the couple to agree to it").check();
  await planner.getByRole("button", { name: "Save settings" }).click();
  await expect(planner.getByRole("status")).toHaveText("Settings saved.");

  const couple = await phone();
  await join(couple, code, "Ava Stone");
  await expect(couple.getByRole("heading", { level: 1 })).toContainText("Ava");
  await couple.getByText(/^Later/).click();
  await couple.getByRole("button", { name: "Mark done: Send the guest list" }).click();
  await expect(couple.getByText(/^1 of \d+ of your to-dos done$/)).toBeVisible();

  await planner.goto("/planner");
  await planner.getByRole("link", { name }).first().click();
  await planner.getByLabel("New question").fill("Any food allergies?");
  await planner.getByRole("button", { name: "Ask", exact: true }).click();
  await expect(planner.getByText("Waiting for an answer")).toBeVisible();
  await couple.reload();
  await couple.getByLabel("Any food allergies?").fill("Peanuts, only Uncle Joe");
  await couple.getByRole("button", { name: "Send answer" }).click();
  await expect(couple.getByRole("status")).toHaveText("Saved. Your planner can see it.");
  await planner.reload();
  await expect(planner.locator("#questions")).toContainText("Peanuts, only Uncle Joe");
  await planner.getByRole("link", { name: "Agreement" }).click();

  await couple.getByRole("link", { name: "Review Agreement" }).click();
  await expect(couple.getByText("We will plan your day.")).toBeVisible();
  await couple.getByLabel("Type your full name to agree").fill("Ava Stone");
  await couple.getByRole("button", { name: "I agree" }).click();
  await expect(couple.getByText(/^Ava Stone agreed for both of you on /)).toBeVisible();

  await planner.reload();
  await expect(planner.getByText("Ava Stone")).toBeVisible();
  await planner.getByRole("main").getByRole("link", { name }).click();
  await expect(planner.getByText("Works for one more person, then switches off.")).toBeVisible();
});

test("the envelope is sealed once on each device, and again when they ask", async ({ planner, phone }) => {
  const code = await addWedding(planner, unique("Maya & Leo"));
  const couple = await phone();
  await join(couple, code, "Maya");
  const button = couple.getByRole("button", { name: "Open your invitation" });
  await expect(button).toHaveCount(0);
  await expect(couple.getByRole("main")).toBeFocused();
  await couple.reload();
  await expect(couple.getByRole("heading", { level: 1 })).toContainText("Maya");
  await expect(button).toHaveCount(0);

  await couple.getByRole("button", { name: "Seal the envelope again" }).click();
  await expect(button).toBeFocused();
  // Nothing under it can be reached, and a keyboard opens it too.
  await couple.keyboard.press("Tab");
  expect(await couple.evaluate(() => document.activeElement?.closest(".pages, .bar"))).toBeNull();
  await button.focus();
  await couple.keyboard.press("Escape");
  await expect(button).toHaveCount(0);

  await planner.getByRole("link", { name: "See it as the couple" }).click();
  await expect(planner.getByRole("heading", { level: 1 })).toContainText("Maya");
  await expect(planner.getByRole("button", { name: "Open your invitation" })).toHaveCount(0);
});

test("on the first day, with no date or place yet, the flowers stay clear of the names", async ({ planner, phone }) => {
  const code = await addWedding(planner, unique("Ava & Noah"));
  const couple = await phone();
  await join(couple, code, "Ava");
  const names = (await couple.locator(".invite .names").boundingBox())!;
  const flowers = (await couple.locator(".invite .flowers").boundingBox())!;
  // Under the names, or next to them. The picture has some air on its right side.
  const under = flowers.y - (names.y + names.height);
  const beside = names.x + 32 - (flowers.x + flowers.width);
  expect(Math.max(under, beside)).toBeGreaterThanOrEqual(0);
});

test("a file goes up, is shared, replaced and taken away", async ({ planner, phone }) => {
  const code = await addWedding(planner, unique("Files"));
  const couple = await phone();
  await join(couple, code, "Mia");
  await expect(couple.getByRole("heading", { level: 1 })).toBeVisible();

  const files = planner.locator("#files");
  const upload = async (name: string, mimeType: string, buffer: Buffer) => {
    await files.getByLabel("Add a file (up to 25 MB)").setInputFiles({ name, mimeType, buffer });
    await files.getByRole("button", { name: "Upload" }).click();
    await expect(files.getByRole("status")).toContainText("Uploaded. Only you can see it");
    await expect(files.getByRole("link", { name })).toBeVisible();
    await couple.reload();
    await expect(couple.getByRole("heading", { level: 1 })).toBeVisible();
    await expect(couple.getByText(name)).toHaveCount(0);
    await files.getByLabel(`Who can see ${name}`).selectOption("The couple");
    await files.getByRole("listitem").filter({ hasText: name }).getByRole("button", { name: "Save" }).click();
    await expect(files.getByRole("status")).toHaveCount(0);
  };
  await upload("Seating.csv", "text/csv", Buffer.from("table 1"));
  await upload("Roses.png", "image/png", PNG);
  await couple.reload();

  const picture = couple.getByRole("img", { name: "Roses.png" });
  await picture.scrollIntoViewIfNeeded();
  await expect.poll(() => picture.evaluate((img: HTMLImageElement) => img.naturalWidth)).toBe(1);

  const open = async () => {
    const download = couple.waitForEvent("download");
    await couple.getByRole("link", { name: "Seating.csv" }).click();
    return readFile(await (await download).path(), "utf8");
  };
  expect(await open()).toBe("table 1");

  const row = files.getByRole("listitem").filter({ hasText: "Seating.csv" });
  await row.getByText("Replace or delete").click();
  await row.getByLabel("New version of Seating.csv").setInputFiles({
    name: "Seating.csv",
    mimeType: "text/csv",
    buffer: Buffer.from("table 2"),
  });
  await row.getByRole("button", { name: "Replace" }).click();
  await expect(files.getByRole("status")).toContainText("Replaced.");
  expect(await open()).toBe("table 2");

  await row.getByText("Replace or delete").click();
  await row.getByRole("button", { name: "Delete for everyone" }).click();
  await expect(row).toHaveCount(0);
  await couple.reload();
  await expect(couple.getByRole("img", { name: "Roses.png" })).toBeVisible();
  await expect(couple.getByText("Seating.csv")).toHaveCount(0);
});

test("after signing out, the back button shows nothing", async ({ planner, phone }) => {
  const name = unique("Lena & Max");
  const code = await addWedding(planner, name);
  const couple = await phone();
  const email = await join(couple, code, "Lena");
  await couple.getByRole("link", { name: "See your to-dos on a calendar" }).click();
  await expect(couple.getByRole("navigation", { name: "Month" })).toBeVisible();
  await couple.getByRole("button", { name: "Sign out" }).click();
  await expect(couple).toHaveURL("/");
  await couple.goBack();
  await expect(couple.getByRole("heading", { name: "Log in" })).toBeVisible();

  // And back in with only an email.
  await couple.getByLabel("Email").fill(email);
  await couple.getByRole("button", { name: "Email me a code" }).click();
  await typeEmailedCode(couple, email);
  await expect(couple.getByRole("heading", { level: 1 })).toContainText("Lena");
});

test("someone turned away gets in once the planner says so", async ({ planner, phone }) => {
  const name = unique("Full house");
  const code = await addWedding(planner, name);
  for (const person of ["Ada", "Ben"]) {
    const couple = await phone();
    await join(couple, code, person);
    await expect(couple.getByRole("heading", { level: 1 })).toBeVisible();
  }
  const cousin = await phone();
  await cousin.goto("/join");
  await cousin.getByLabel("Code").fill(code);
  await cousin.getByRole("button", { name: "Continue" }).click();
  await expect(cousin.getByRole("alert")).toContainText("Ask your planner to let you in");

  await planner.goto("/planner");
  const note = planner.getByRole("status").filter({ hasText: name });
  await expect(note).toContainText("the join code is used up");
  await note.getByRole("button", { name: "Let one more person in" }).click();
  await expect(note).toHaveCount(0);

  await cousin.getByRole("button", { name: "Continue" }).click();
  await expect(cousin.getByLabel("Your name")).toBeVisible();
});

test("the business name opens the website, and there is a way back", async ({ planner, phone }) => {
  const code = await addWedding(planner, unique("Website"));
  const couple = await phone();
  await join(couple, code, "Zoe");
  await expect(couple.getByRole("heading", { level: 1 })).toBeVisible();
  for (const [page, back, home] of [[planner, "Your weddings", /\/planner$/], [couple, "Your wedding", /\/weddings\//]] as const) {
    await page.locator("header.bar a").first().click();
    await expect(page).toHaveURL("/");
    await page.getByRole("link", { name: back, exact: true }).click();
    await expect(page).toHaveURL(home);
  }
});

test("signing out everywhere reaches the other phone", async ({ planner, phone }) => {
  const code = await addWedding(planner, unique("Two phones"));
  const first = await phone();
  const email = await join(first, code, "Iris");
  await expect(first.getByRole("heading", { level: 1 })).toBeVisible();
  const second = await phone();
  await second.goto("/login");
  await second.getByLabel("Email").fill(email);
  await second.getByRole("button", { name: "Email me a code" }).click();
  await typeEmailedCode(second, email);
  // A new phone, so the envelope is sealed on this one.
  await second.getByRole("button", { name: "Open your invitation" }).click();
  await second.getByText("Lost your phone?").click();
  await second.getByRole("button", { name: "Sign out everywhere" }).click();
  await expect(second.getByRole("heading", { name: "Log in" })).toBeVisible();
  await first.getByRole("link", { name: "See your to-dos on a calendar" }).click();
  await expect(first.getByRole("heading", { name: "Log in" })).toBeVisible();
});

test("the Google button goes to Google", async ({ phone }) => {
  const page = await phone();
  await page.goto("/login");
  const address = await page.getByRole("link", { name: "Continue with Google" }).getAttribute("href");
  const answer = await page.request.get(address!, { maxRedirects: 0 });
  expect(answer.headers()["location"]).toMatch(/^https:\/\/accounts\.google\.com\/.*code_challenge=/);
});

test("the planner's website changes when she saves it", async ({ planner, phone }) => {
  await planner.goto("/planner/website");
  const words = unique("Est.");
  await planner.getByLabel("One line under your name").fill(words);
  await planner.getByRole("button", { name: "Save", exact: true }).click();
  await expect(planner.getByRole("status")).toHaveText("Saved. Your website shows it now.");
  const visitor = await phone();
  await visitor.goto("/");
  await expect(visitor.getByText(words).first()).toBeVisible();
});

test("what a visitor writes reaches the planner's inbox", async ({ planner, phone }) => {
  const visitor = await phone();
  await visitor.goto("/");
  await visitor.getByRole("link", { name: "Write to me" }).first().click();
  const words = unique("Are you free in June?");
  await visitor.getByLabel("Your name").fill("Lena");
  await visitor.getByLabel("Your email").fill("lena@example.com");
  await visitor.getByLabel("Message").fill(words);
  await visitor.getByRole("button", { name: "Send" }).click();
  await expect(visitor.getByRole("heading", { name: "Thank you" })).toBeVisible();
  await planner.goto("/dev-login/mail");
  await expect(planner.getByText(words)).toBeVisible();
});

test("every page fits the screen, and the browser blocks nothing", async ({ planner, phone }) => {
  await planner.goto("/planner");
  const wedding = await planner.getByRole("link", { name: /Sofia & James/ }).first().getAttribute("href");
  await planner.goto(wedding!);
  const contract = await planner.getByRole("link", { name: "Planning agreement" }).getAttribute("href");
  const preview = `${wedding}/preview`;
  const visitor = await phone();
  const visits = [
    ...["/", "/write", "/login", "/join", "/nothing-here"].map((address) => [visitor, address] as const),
    ...["/planner", "/planner/calendar", "/planner/search?q=o", "/planner/checklist", "/planner/website"].map(
      (address) => [planner, address] as const,
    ),
    ...[wedding!, contract!, preview, `${preview}/calendar`, contract!.replace("/documents", "/preview/documents")].map(
      (address) => [planner, address] as const,
    ),
  ];
  for (const [page, address] of visits) {
    await page.goto(address);
    await expect(page.getByRole("heading", { level: 1 }).first()).toBeVisible();
    await page.evaluate(() => document.querySelectorAll("details").forEach((box) => (box.open = true)));
    const tooWide = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(tooWide, address).toBeLessThanOrEqual(0);
  }
  await expect(planner.getByRole("button", { name: "I agree" })).toBeDisabled();
});
