// A pretend server and one of everything it can send, for testing what the pages say and do.

import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { createMemoryRouter } from "react-router";
import { RouterProvider } from "react-router/dom";
import { afterEach, vi } from "vitest";
import { routes } from "./routes.tsx";
import type {
  CoupleDocumentPage,
  CoupleTask,
  CoupleWedding,
  Me,
  MonthPage,
  PlannerTask,
  PlannerWedding,
  Question,
} from "./types.ts";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

export const WEDDING = "11111111-1111-4111-8111-111111111111";

export const stranger: Me = { role: null, businessName: "Juniper & Vale", emailReady: true, formToken: "token" };
export const sofia: Me = { ...stranger, role: "COUPLE" };
export const planner: Me = { ...stranger, role: "PLANNER" };

export const refused = (status: number, problem: string, fields: string[] = []) =>
  Response.json({ problem, fields }, { status });

type Answer = unknown | ((body: unknown) => unknown);

/** What was sent to the server, like "PUT /api/planner/website". */
export interface Sent {
  what: string;
  body: unknown;
  token: string | null;
}

/** Opens a page. `answers` are what the server says, by method and address. Anything else is "not found". */
export async function open(address: string, me: Me, answers: Record<string, Answer> = {}) {
  const sent: Sent[] = [];
  const all: Record<string, Answer> = { "GET /api/me": me, "GET /api/planner/weddings": [], ...answers };
  vi.stubGlobal("fetch", async (path: string, { method = "GET", headers = {}, body }: RequestInit = {}) => {
    const what = `${method} ${path}`;
    const read = typeof body === "string" ? JSON.parse(body) : body;
    if (method !== "GET") sent.push({ what, body: read, token: new Headers(headers).get("X-Form-Token") });
    const answer = all[what];
    const said = typeof answer === "function" ? await answer(read) : answer;
    if (said instanceof Response) return said.clone();
    if (said === undefined) return what in all ? new Response(null, { status: 204 }) : refused(404, "NOT_FOUND");
    return Response.json(said);
  });
  const left = vi.fn();
  vi.stubGlobal("location", { ...window.location, assign: left, reload: vi.fn() });
  vi.stubGlobal("scrollTo", vi.fn());
  const router = createMemoryRouter(routes, { initialEntries: [address] });
  const view = render(<RouterProvider router={router} />);
  await screen.findByRole("main");
  return {
    ...view,
    user: userEvent.setup(),
    sent,
    /** Where the page went, for addresses the server answers itself. */
    left,
    at: () => router.state.location.pathname + router.state.location.search,
    text: () => document.body.textContent ?? "",
  };
}

/** Picks a file and sends its form. jsdom can't put a picked file into a form, so this does. Real uploads are in e2e. */
export function sendFile(label: string, file: File, place: Pick<typeof screen, "getByLabelText"> = screen) {
  const input = place.getByLabelText<HTMLInputElement>(label);
  vi.stubGlobal(
    "FormData",
    class extends FormData {
      constructor(form?: HTMLFormElement) {
        super(form);
        if (form && form === input.form) this.set(input.name, file);
      }
      // The real one copies the file, and with it loses the size a test gave it.
      override get(name: string) {
        return name === input.name ? file : super.get(name);
      }
    },
  );
  fireEvent.submit(input.form!);
}

export const coupleTask = (title: string, changes: Partial<CoupleTask> = {}): CoupleTask => ({
  id: title,
  title,
  dueDate: null,
  done: false,
  late: false,
  ...changes,
});

export const plannerTask = (title: string, changes: Partial<PlannerTask> = {}): PlannerTask => ({
  ...coupleTask(title),
  weddingId: WEDDING,
  weddingName: "Sofia & James",
  forCouple: false,
  ...changes,
});

export const coupleWedding = (changes: Partial<CoupleWedding> = {}): CoupleWedding => ({
  id: WEDDING,
  name: "Sofia & James",
  previewOf: null,
  invitation: { first: "Sofia", second: "James", day: null, year: null, place: null, daysToGo: null },
  tasks: [],
  later: [],
  finished: [],
  questions: [],
  documents: [],
  files: [],
  pictures: [],
  links: [],
  payments: [],
  plannerPhone: "",
  ...changes,
});

export const question = (words: string, changes: Partial<Question> = {}): Question => ({
  id: words,
  words,
  answer: null,
  answeredBy: null,
  answeredOn: null,
  ...changes,
});

export const coupleDocument = (changes: Partial<CoupleDocumentPage> = {}): CoupleDocumentPage => ({
  id: "contract",
  title: "Contract",
  weddingName: "Sofia & James",
  previewOf: null,
  updatedOn: "2027-01-01",
  version: 2,
  body: "The published words",
  canAgree: true,
  agreedAs: null,
  agreedOn: null,
  ...changes,
});

export const plannerWedding = (changes: Partial<PlannerWedding> = {}): PlannerWedding => ({
  id: WEDDING,
  name: "Sofia & James",
  weddingDate: null,
  place: null,
  openSpots: 2,
  turnedAway: false,
  joinCode: "ABCD-2345",
  joinMessage: "Hi! I made a private page for your wedding.\n\nType this code: ABCD-2345",
  people: [],
  tasks: [],
  later: [],
  finished: [],
  questions: [],
  documents: [],
  files: [],
  links: [],
  payments: [],
  notes: [],
  ...changes,
});

/** The week of October 16, 2027, which is a Saturday. */
export const october = (changes: Record<string, Partial<MonthPage["days"][number]>> = {}): MonthPage => ({
  title: "October 2027",
  previous: "2027-09",
  next: "2027-11",
  days: Array.from({ length: 7 }, (_, i) => {
    const date = `2027-10-${10 + i}`;
    return { date, inMonth: true, today: false, weddings: [], tasks: [], ...changes[date] };
  }),
});
