// Text someone typed doesn't disappear without a question.

import { fireEvent, screen, waitFor } from "@testing-library/react";
import { beforeEach, expect, test, vi } from "vitest";
import { open, planner, plannerWedding, WEDDING } from "./testing.tsx";
import type { PlannerDocument } from "./types.ts";

const PAGE = `/planner/weddings/${WEDDING}`;
const DOCUMENT = `${PAGE}/documents/d`;
const HOME = { "GET /api/planner": { tasks: [], weddings: [] } };
const timeline: PlannerDocument = {
  id: "d",
  title: "Timeline",
  weddingId: WEDDING,
  weddingName: "Sofia & James",
  editorText: "ceremony at 4",
  hasDraft: false,
  version: 1,
  publishedOn: "2027-01-02",
  audience: "COUPLE",
  needsAgreement: false,
  agreements: [],
};

const ask = vi.fn();
beforeEach(() => {
  ask.mockReset();
  vi.stubGlobal("confirm", ask);
});

const closeTab = () => !window.dispatchEvent(new Event("beforeunload", { cancelable: true }));
const lookAway = (to: "hidden" | "visible") => {
  vi.spyOn(document, "visibilityState", "get").mockReturnValue(to);
  fireEvent(document, new Event("visibilitychange"));
};

test("a half-written note stays if they don't want to leave, and they can leave anyway", async () => {
  const page = await open(PAGE, planner, { [`GET /api${PAGE}`]: plannerWedding(), ...HOME });
  const note = screen.getByLabelText<HTMLTextAreaElement>("New note");
  await page.user.type(note, "Ask about a tent");
  expect(closeTab()).toBe(true);

  ask.mockReturnValue(false);
  await page.user.click(screen.getByRole("link", { name: "All weddings" }));
  expect(ask).toHaveBeenCalledOnce();
  expect(page.at()).toBe(PAGE);
  expect(note.value).toBe("Ask about a tent");
  await page.user.click(screen.getByRole("button", { name: "Sign out" }));
  expect(ask).toHaveBeenCalledTimes(2);
  expect(page.sent).toEqual([]);

  ask.mockReturnValue(true);
  await page.user.click(screen.getByRole("link", { name: "All weddings" }));
  await waitFor(() => expect(page.at()).toBe("/planner"));
});

test("nobody is asked when everything is saved, or for jumping around on the page", async () => {
  const page = await open(PAGE, planner, {
    [`GET /api${PAGE}`]: plannerWedding(),
    [`POST /api${PAGE}/notes`]: undefined,
    ...HOME,
  });
  const note = screen.getByLabelText<HTMLTextAreaElement>("New note");
  await page.user.type(note, "Ask about a tent");
  await page.user.click(screen.getByRole("link", { name: "Payments" }));
  await page.user.click(screen.getByRole("button", { name: "Add note" }));
  await waitFor(() => expect(note.value).toBe(""));
  expect(closeTab()).toBe(false);
  await page.user.click(screen.getByRole("link", { name: "All weddings" }));
  await waitFor(() => expect(page.at()).toBe("/planner"));
  expect(ask).not.toHaveBeenCalled();
});

test("a document becomes a draft when she goes to another app", async () => {
  let saved = timeline;
  const page = await open(DOCUMENT, planner, {
    [`GET /api${DOCUMENT}`]: () => saved,
    [`PUT /api${DOCUMENT}/draft`]: (body: unknown) => {
      saved = { ...timeline, hasDraft: true, editorText: (body as { text: string }).text };
    },
  });
  lookAway("hidden");
  expect(page.sent).toEqual([]);
  lookAway("visible");
  await page.user.type(screen.getByLabelText("Timeline"), "!");
  expect(closeTab()).toBe(true);
  lookAway("hidden");
  await screen.findByText("You have changes that aren't published.");
  expect(page.sent.map(({ what, body }) => [what, body])).toEqual([[`PUT /api${DOCUMENT}/draft`, { text: "ceremony at 4!" }]]);
  expect(closeTab()).toBe(false);
  lookAway("hidden");
  expect(page.sent).toHaveLength(1);
});

test("deleting a document doesn't ask about the text in it", async () => {
  const page = await open(DOCUMENT, planner, {
    [`GET /api${DOCUMENT}`]: timeline,
    [`DELETE /api${DOCUMENT}`]: undefined,
    [`GET /api${PAGE}`]: plannerWedding(),
  });
  await page.user.type(screen.getByLabelText("Timeline"), "!");
  await page.user.click(screen.getByText("Delete this document"));
  await page.user.click(screen.getByRole("button", { name: "Delete document" }));
  await waitFor(() => expect(page.at()).toBe(PAGE));
  expect(ask).not.toHaveBeenCalled();
});
