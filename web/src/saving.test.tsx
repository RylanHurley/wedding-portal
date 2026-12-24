// What happens to a change when something goes wrong on the way.

import { screen, waitFor } from "@testing-library/react";
import { expect, test } from "vitest";
import { open, planner, plannerWedding, refused, WEDDING } from "./testing.tsx";

const PAGE = `/planner/weddings/${WEDDING}`;
const ADD = `POST /api${PAGE}/notes`;

async function addNote(answer: unknown, more: Record<string, unknown> = {}) {
  const page = await open(PAGE, planner, { [`GET /api${PAGE}`]: plannerWedding(), [ADD]: answer, ...more });
  await page.user.type(screen.getByLabelText("New note"), "Ask about a tent");
  await page.user.click(screen.getByRole("button", { name: "Add note" }));
  return { ...page, box: screen.getByLabelText("New note") as HTMLTextAreaElement };
}

test.each([
  ["no connection", () => Promise.reject(new TypeError("Failed to fetch")), "Check your connection and try again."],
  ["something the server can't take", refused(400, "INVALID", ["body"]), "Check what you typed and try again."],
  ["a wedding that is gone", refused(404, "NOT_FOUND"), "That isn't there anymore."],
  ["a server in trouble", new Response("Something went wrong", { status: 500 }), "Try again in a minute."],
])("%s: says so and keeps what was typed", async (_, answer, words) => {
  const page = await addNote(answer);
  expect((await screen.findByRole("alert")).textContent).toContain(words);
  expect(page.box.value).toBe("Ask about a tent");
});

test("the message goes away once saving works", async () => {
  let works = false;
  const page = await addNote(() => (works ? undefined : refused(400, "INVALID")));
  await screen.findByRole("alert");
  works = true;
  await page.user.click(screen.getByRole("button", { name: "Add note" }));
  await waitFor(() => expect(page.box.value).toBe(""));
  expect(screen.queryByRole("alert")).toBeNull();
});

test("a token that changed in another tab is replaced without anyone noticing", async () => {
  let token = "token";
  const me = () => ({ ...planner, formToken: token });
  let tries = 0;
  const page = await addNote(
    () => {
      token = "new";
      return ++tries === 1 ? refused(403, "FORM_TOKEN") : undefined;
    },
    { "GET /api/me": me },
  );
  await waitFor(() => expect(page.box.value).toBe(""));
  expect(page.sent.map((sent) => sent.token)).toEqual(["token", "new"]);
  expect(screen.queryByRole("alert")).toBeNull();
});

test("a page that can't be trusted anymore isn't retried forever", async () => {
  const page = await addNote(refused(403, "FORM_TOKEN"));
  await screen.findByRole("alert");
  expect(page.sent).toHaveLength(2);
});

test("someone whose sign-in ended goes to the login page", async () => {
  const page = await addNote(refused(401, "SIGNED_OUT"));
  await waitFor(() => expect(page.left).toHaveBeenCalledWith("/login"));
});

test("tapping twice sends it once", async () => {
  let finish = () => {};
  const page = await addNote(() => new Promise<void>((resolve) => (finish = resolve)));
  await page.user.click(screen.getByRole("button", { name: "Add note" }));
  expect(page.box.closest("form")?.getAttribute("aria-busy")).toBe("true");
  finish();
  await waitFor(() => expect(page.box.value).toBe(""));
  expect(page.sent).toHaveLength(1);
});

test("a page that can't load says so and offers to try again", async () => {
  const page = await open(PAGE, planner, { [`GET /api${PAGE}`]: () => Promise.reject(new TypeError("Failed to fetch")) });
  expect(page.text()).toContain("This page didn't load");
  expect(screen.getByRole("button", { name: "Try again" })).toBeTruthy();
});
