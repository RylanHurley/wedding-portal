// Making an account and signing in. Names match the server's tests when both check a part of the same promise.

import { screen, waitFor } from "@testing-library/react";
import { expect, test } from "vitest";
import { open, planner, refused, sofia, stranger, WEDDING } from "./testing.tsx";

const press = (name: string) => screen.getByRole("button", { name });
const link = (name: string) => screen.getByRole("link", { name });

test("a code, an email and they are in", async () => {
  const page = await open("/login", stranger, {
    "POST /api/join": { next: "/join/account" },
    "GET /api/join/account": { wedding: "Sofia & James" },
    "POST /api/login/email": { next: "/login/code" },
    "GET /api/login/code": { email: "sofia@example.com", name: "Sofia Reyes", joining: true },
    "POST /api/login/code": { next: "/home" },
  });
  await page.user.click(link("Enter your code"));
  await page.user.type(await screen.findByLabelText("Code"), "abcd-2345");
  await page.user.click(press("Continue"));

  expect(await screen.findByRole("heading", { name: "Sofia & James" })).toBeTruthy();
  expect(link("Continue with Google").getAttribute("href")).toBe("/oauth2/authorization/google");
  expect(link("What this site keeps about you").getAttribute("href")).toBe("/privacy");
  await page.user.type(screen.getByLabelText("Your name"), "Sofia Reyes");
  await page.user.type(screen.getByLabelText("Email"), "sofia@example.com");
  await page.user.click(press("Email me a code"));

  await screen.findByRole("heading", { name: "Check your email" });
  expect(page.text()).toContain("We sent a 6-digit code to sofia@example.com.");
  await page.user.type(screen.getByLabelText("6-digit code"), "123456");
  await page.user.click(press("Continue"));
  await waitFor(() => expect(page.left).toHaveBeenCalledWith("/home"));
  expect(page.sent.map((sent) => sent.body)).toEqual([
    { code: "abcd-2345" },
    { email: "sofia@example.com", name: "Sofia Reyes", joining: true },
    { code: "123456" },
  ]);
  expect(page.sent.every((sent) => sent.token === "token")).toBe(true);
});

test("only someone signed in is offered sign out", async () => {
  const before = await open("/join", stranger);
  expect(before.text()).toContain("Already have an account?");
  expect(before.text()).not.toContain("Sign out");
  before.unmount();
  const after = await open("/join", sofia);
  expect(after.text()).toContain("Sign out");
  expect(after.text()).not.toContain("Already have an account?");
});

test("the planner's side only opens through Google", async () => {
  const page = await open("/login", stranger, { "POST /api/login/email": { next: "/oauth2/authorization/google" } });
  await page.user.type(screen.getByLabelText("Email"), "planner@example.com");
  await page.user.click(press("Email me a code"));
  await waitFor(() => expect(page.left).toHaveBeenCalledWith("/oauth2/authorization/google"));
});

test("only a Google account with a confirmed email gets in", async () => {
  const page = await open("/login?error", stranger);
  expect(page.text()).toContain("That sign-in didn't work");
});

test("a stranger's email gets nothing and the page does not say so", async () => {
  const page = await open("/login/code", stranger, {
    "GET /api/login/code": { email: "stranger@example.com", name: null, joining: false },
  });
  expect(page.text()).toContain("If stranger@example.com has an account, a 6-digit code is on its way.");
});

test("guessing an email code runs out of tries", async () => {
  let problem = "WRONG";
  const page = await open("/login/code", stranger, {
    "GET /api/login/code": { email: "sofia@example.com", name: null, joining: false },
    "POST /api/login/code": () => refused(400, problem),
    "POST /api/login/email": { next: "/login/code" },
  });
  await page.user.type(screen.getByLabelText("6-digit code"), "111111");
  await page.user.click(press("Continue"));
  expect((await screen.findByRole("alert")).textContent).toContain("didn't match");
  problem = "OVER";
  await page.user.click(press("Continue"));
  await waitFor(() => expect(screen.getByRole("alert").textContent).toContain("doesn't work anymore"));
  await page.user.click(press("Send a new code"));
  await screen.findByText("We sent a new code.");
  expect(page.sent.at(-1)?.body).toEqual({ email: "sofia@example.com", name: null, joining: false });
});

test("one address cannot be flooded with codes", async () => {
  const page = await open("/login", stranger, { "POST /api/login/email": refused(429, "TOO_MANY") });
  await page.user.type(screen.getByLabelText("Email"), "sofia@example.com");
  await page.user.click(press("Email me a code"));
  expect((await screen.findByRole("alert")).textContent).toContain("That's a lot of codes");
});

test.each([
  ["START_OVER", "type your code one more time"],
  ["CODE_USED_UP", "already been used by two people"],
])("someone who can't finish signing up is told why: %s", async (kind, words) => {
  const page = await open("/join/account", stranger, {
    "GET /api/join/account": { wedding: "Sofia & James" },
    "POST /api/login/email": refused(409, kind),
  });
  await page.user.type(screen.getByLabelText("Your name"), "Sofia");
  await page.user.type(screen.getByLabelText("Email"), "sofia@example.com");
  await page.user.click(press("Email me a code"));
  expect((await screen.findByRole("alert")).textContent).toContain(words);
  expect(page.at()).toBe(`/join?problem=${kind}`);
});

test.each([
  ["WRONG_CODE", "didn't match"],
  ["CODE_USED_UP", "already been used by two people"],
  ["LOCKED", "Too many tries"],
])("a wedding code that doesn't work says what to do: %s", async (kind, words) => {
  const page = await open("/join", sofia, { "POST /api/join": refused(400, kind) });
  await page.user.type(screen.getByLabelText("Code"), "WRONG");
  await page.user.click(press("Continue"));
  expect((await screen.findByRole("alert")).textContent).toContain(words);
  expect((screen.getByLabelText("Code") as HTMLInputElement).value).toBe("WRONG");
});

test("a step opened out of order goes back to the start of it", async () => {
  const startOver = refused(404, "START_OVER");
  const code = await open("/login/code", stranger, { "GET /api/login/code": startOver });
  expect(code.at()).toBe("/login");
  code.unmount();
  const account = await open("/join/account", stranger, { "GET /api/join/account": startOver });
  expect(account.at()).toBe("/join");
});

test("without an email service only Google is offered", async () => {
  const page = await open("/login", { ...stranger, emailReady: false });
  expect(link("Continue with Google")).toBeTruthy();
  expect(page.text()).not.toContain("Email me a code");
});

test("someone in one wedding goes straight to it, and someone in none is asked for a code", async () => {
  const none = await open("/weddings", sofia, { "GET /api/weddings": [] });
  expect(none.at()).toBe("/join");
  none.unmount();
  const one = await open("/weddings", sofia, {
    "GET /api/weddings": [{ id: WEDDING, name: "Sofia & James", weddingDate: null }],
  });
  expect(one.at()).toBe(`/weddings/${WEDDING}`);
});

test("someone in two weddings gets a list", async () => {
  const page = await open("/weddings", sofia, {
    "GET /api/weddings": [
      { id: WEDDING, name: "Sofia & James", weddingDate: "2027-06-19" },
      { id: "2", name: "Priya & Dan", weddingDate: null },
    ],
  });
  expect(link("Sofia & JamesJune 19, 2027").getAttribute("href")).toBe(`/weddings/${WEDDING}`);
  expect(page.text()).toContain("Priya & Dan");
});

test("signing out leaves the page, and so does signing out everywhere", async () => {
  const page = await open("/planner", planner, {
    "GET /api/planner": { tasks: [], weddings: [] },
    "POST /api/logout": undefined,
    "POST /api/sign-out-everywhere": undefined,
  });
  await page.user.click(press("Sign out"));
  await waitFor(() => expect(page.left).toHaveBeenCalledWith("/"));
  await page.user.click(press("Sign out everywhere"));
  await waitFor(() => expect(page.left).toHaveBeenCalledWith("/login"));
});
