// What the couple reads on their pages, and what the planner's preview of them can't do.

import { screen, waitFor, within } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import {
  coupleDocument,
  coupleTask,
  coupleWedding,
  october,
  open,
  planner,
  question,
  refused,
  sofia,
  WEDDING,
} from "./testing.tsx";
import type { CoupleWedding } from "./types.ts";

const PAGE = `/weddings/${WEDDING}`;
const PREVIEW = `/planner/weddings/${WEDDING}/preview`;
const see = (changes: Partial<CoupleWedding>) =>
  open(PAGE, sofia, { [`GET /api${PAGE}`]: coupleWedding(changes) });
const card = { first: "Sofia", second: "Jim", day: "Saturday, the nineteenth of June", year: "two thousand twenty-seven" };

test("the card shows the edited details and the countdown", async () => {
  const soon = await see({ invitation: { ...card, place: "The Glasshouse", daysToGo: 10 } });
  expect(soon.text()).toContain("Saturday, the nineteenth of June");
  expect(soon.text()).toContain("The Glasshouse");
  expect(soon.text()).toContain("10 days to go");
  expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Sofia & Jim");
  soon.unmount();
  const tomorrow = await see({ invitation: { ...card, place: null, daysToGo: 1 } });
  expect(tomorrow.text()).toContain("1 day to go");
  tomorrow.unmount();
  const today = await see({ invitation: { ...card, place: null, daysToGo: 0 } });
  expect(today.text()).toContain("Today's the day");
  expect(today.text()).not.toContain("to go");
  today.unmount();
  const after = await see({ invitation: { ...card, place: null, daysToGo: null } });
  expect(after.text()).not.toMatch(/to go|Today's/);
});

/** jsdom has no modal dialogs, so without this the page opens right away, like in a very old browser. */
function withDialogs(motion: boolean) {
  Object.assign(HTMLDialogElement.prototype, {
    showModal(this: HTMLDialogElement) { this.open = true; },
    close(this: HTMLDialogElement) { this.open = false; },
  });
  vi.stubGlobal("matchMedia", () => ({ matches: motion }));
}
afterEach(() => {
  localStorage.clear();
  Reflect.deleteProperty(HTMLDialogElement.prototype, "showModal");
  Reflect.deleteProperty(HTMLDialogElement.prototype, "close");
});
const envelope = () => screen.queryByRole("button", { name: "Open your invitation" });

test("the envelope is sealed the first time, and again when they ask", async () => {
  withDialogs(false);
  const first = await see({ invitation: { ...card, place: null, daysToGo: 10 } });
  expect(first.container.querySelector(".seal")?.textContent).toBe("S&J");
  // With motion turned off it just opens.
  await first.user.click(envelope()!);
  expect(envelope()).toBeNull();
  expect(document.activeElement).toBe(screen.getByRole("main"));
  first.unmount();
  const second = await see({});
  expect(envelope()).toBeNull();
  await second.user.click(screen.getByRole("button", { name: "Seal the envelope again" }));
  expect(envelope()).not.toBeNull();
});

test("a second tap skips the rest of the opening", async () => {
  withDialogs(true);
  const page = await see({});
  await page.user.click(envelope()!);
  expect(envelope()).not.toBeNull();
  await page.user.click(envelope()!);
  expect(envelope()).toBeNull();
});

test("the envelope still opens when the browser won't remember it, and the planner never gets one", async () => {
  withDialogs(false);
  const blocked = () => { throw new Error("blocked"); };
  const read = vi.spyOn(Storage.prototype, "getItem").mockImplementation(blocked);
  const write = vi.spyOn(Storage.prototype, "setItem").mockImplementation(blocked);
  const page = await see({});
  await page.user.click(envelope()!);
  expect(envelope()).toBeNull();
  page.unmount();
  read.mockRestore();
  write.mockRestore();
  await open(PREVIEW, planner, { [`GET /api${PREVIEW}`]: coupleWedding({ previewOf: "Sofia" }) });
  expect(envelope()).toBeNull();
  expect(screen.queryByRole("button", { name: "Seal the envelope again" })).toBeNull();
});

test("the couple sees only what is theirs", async () => {
  const page = await see({
    tasks: [coupleTask("Pick readings", { dueDate: "2027-06-19", late: true })],
    links: [{ id: "1", title: "Mood board", url: "https://www.canva.com/x" }],
    payments: [
      { id: "1", title: "Deposit", amount: "1500.00", dueDate: "2027-05-19", receivedOn: null, late: false },
      { id: "2", title: "Flowers", amount: "20.50", dueDate: null, receivedOn: null, late: false },
    ],
  });
  for (const words of ["0 of 1 of your to-dos done", "Due Sat, Jun 19", "Late", "$1,500.00", "$20.50", "Not received yet"]) {
    expect(page.text()).toContain(words);
  }
  const board = screen.getByRole("link", { name: "Mood board ↗" });
  expect(board.getAttribute("rel")).toBe("noopener noreferrer");
});

test("a payment shows as received once the planner marks it", async () => {
  const deposit = { id: "1", title: "Deposit", amount: "500.00", dueDate: "2027-05-19", receivedOn: null, late: false };
  const before = await see({ payments: [deposit] });
  expect(before.text()).toContain("Due May 19, 2027");
  before.unmount();
  const after = await see({ payments: [{ ...deposit, receivedOn: "2027-05-01" }] });
  expect(after.text()).toContain("Received May 1, 2027");
  expect(after.text()).not.toContain("Due May 19, 2027");
});

test("an agreement asks again after a new version", async () => {
  const terms = { id: "terms", title: "Terms", updatedOn: "2027-01-01", needsYourOk: true };
  const asking = await see({ documents: [terms] });
  expect(asking.text()).toContain("Needs your OK");
  expect(asking.text()).toContain("Read it and agree");
  asking.unmount();
  const agreed = await see({ documents: [{ ...terms, needsYourOk: false }] });
  expect(agreed.text()).not.toContain("Needs your OK");
  expect(agreed.text()).not.toContain("Next up");
});

test("a wedding with nothing shared yet says so", async () => {
  expect((await see({})).text()).toContain("Your planner will share plans and documents here.");
});

test("the couple can tick only their own to-dos", async () => {
  let done = false;
  const task = coupleTask("Send the guest count");
  const page = await open(PAGE, sofia, {
    [`GET /api${PAGE}`]: () => coupleWedding(done ? { finished: [{ ...task, done }] } : { tasks: [task] }),
    [`PUT /api${PAGE}/tasks/${task.id}/done`]: (body: unknown) => {
      done = (body as { done: boolean }).done;
    },
  });
  await page.user.click(screen.getByRole("button", { name: "Mark done: Send the guest count" }));
  await screen.findByText("Finished (1)");
  expect(page.text()).toContain("1 of 1 of your to-dos done");
  expect(page.text()).toContain("You're all caught up for now.");
  await page.user.click(screen.getByText("Finished (1)"));
  await page.user.click(screen.getByRole("button", { name: "Mark not done: Send the guest count" }));
  await screen.findByRole("button", { name: "Mark done: Send the guest count" });
});

test("an agreement counts only for the version they read", async () => {
  let version = 2;
  const path = `${PAGE}/documents/contract`;
  const page = await open(path, sofia, {
    [`GET /api${path}`]: () => coupleDocument({ version, body: `version ${version}` }),
    [`POST /api${path}/agree`]: () => refused(409, "NEWER_VERSION"),
  });
  version = 3;
  await page.user.type(screen.getByLabelText("Type your full name to agree"), "Sofia Reyes");
  await page.user.click(screen.getByRole("button", { name: "I agree" }));
  await screen.findByText("version 3");
  expect(page.text()).toContain("Your planner just updated this. Please read the new version first.");
  expect(page.sent[0]?.body).toEqual({ version: 2, name: "Sofia Reyes" });
});

test("a couple answers a question and can change the answer", async () => {
  let asked = question("Any allergies?");
  const page = await open(PAGE, sofia, {
    [`GET /api${PAGE}`]: () => coupleWedding({ questions: [asked] }),
    [`PUT /api${PAGE}/questions/${asked.id}/answer`]: (body: unknown) => {
      asked = { ...asked, answer: (body as { answer: string }).answer, answeredBy: "Sofia", answeredOn: "2027-01-02" };
    },
  });
  await page.user.type(screen.getByLabelText("Any allergies?"), "Peanuts");
  await page.user.click(screen.getByRole("button", { name: "Send answer" }));
  await screen.findByText("Saved. Your planner can see it.");
  expect(page.text()).toContain("Answered (1)");
  expect(page.text()).toContain("Sofia, Jan 2");
  await page.user.click(screen.getByText("Answered (1)"));
  await page.user.click(screen.getByText("Change your answer"));
  const box = screen.getByLabelText("New answer") as HTMLTextAreaElement;
  expect(box.value).toBe("Peanuts");
  await page.user.clear(box);
  await page.user.type(box, "Peanuts and milk");
  await page.user.click(screen.getByRole("button", { name: "Save" }));
  await waitFor(() => expect(asked.answer).toBe("Peanuts and milk"));
  expect(page.sent.map((each) => each.body)).toEqual([
    { answer: "Peanuts", insteadOf: null },
    { answer: "Peanuts and milk", insteadOf: "Peanuts" },
  ]);
});

test("when the other one answered first, nothing typed is lost", async () => {
  let asked = question("First dance?");
  const page = await open(PAGE, sofia, {
    [`GET /api${PAGE}`]: () => coupleWedding({ questions: [asked] }),
    [`PUT /api${PAGE}/questions/${asked.id}/answer`]: () => {
      asked = { ...asked, answer: "At Last", answeredBy: "James", answeredOn: "2027-01-02" };
      return refused(409, "ANSWERED");
    },
  });
  await page.user.type(screen.getByLabelText("First dance?"), "Thunder Road");
  await page.user.click(screen.getByRole("button", { name: "Send answer" }));
  const said = await screen.findByRole("alert");
  expect(said.textContent).toContain('You wrote: "Thunder Road"');
  await waitFor(() => expect(document.querySelector(".answer")?.textContent).toBe("At Last"));
});

test("the couple can call the planner, and sees no line about it without a number", async () => {
  const page = await see({ plannerPhone: "+1 (555) 010-0199" });
  expect(screen.getByRole("link", { name: "+1 (555) 010-0199" }).getAttribute("href")).toBe("tel:+15550100199");
  page.unmount();
  expect((await see({})).text()).not.toContain("Call or text");
});

test("dates read the same wherever the phone is", async () => {
  const path = `${PAGE}/documents/contract`;
  const document = coupleDocument({ agreedAs: "Sofia Reyes", agreedOn: "2027-01-02" });
  const page = await open(path, sofia, { [`GET /api${path}`]: document });
  expect(page.text()).toContain("Updated January 1, 2027");
  expect(page.text()).toContain("Sofia Reyes agreed for both of you on January 2, 2027.");
});

test("code typed into a name is shown as text, not run", async () => {
  const name = "<script>alert(1)</script>";
  const page = await see({
    name,
    invitation: { ...card, first: name, place: "<img src=x onerror=alert(1)>", daysToGo: 3 },
  });
  expect(page.text()).toContain(name);
  expect(document.querySelector("main script, main img")).toBeNull();
});

test("the couple's calendar shows theirs", async () => {
  const task = { title: "Steam the veil", done: false, late: true, weddingId: null, weddingName: null, forCouple: false };
  const page = await open(`${PAGE}/calendar?month=2027-10`, sofia, {
    [`GET /api${PAGE}/calendar?month=2027-10`]: {
      previewOf: null,
      month: october({ "2027-10-14": { tasks: [task] }, "2027-10-16": { weddings: ["Your wedding"] } }),
    },
  });
  expect(screen.getByRole("heading", { name: "October 2027" })).toBeTruthy();
  expect(within(screen.getByRole("main")).getByText("Your wedding").className).toBe("big-day");
  expect(screen.getByText("Steam the veil").textContent).toBe("Steam the veilLate");
  expect(screen.getByRole("link", { name: "Month before" }).getAttribute("href")).toBe(`${PAGE}/calendar?month=2027-09`);
  expect(page.text()).toContain("Thu, Oct 14");
  expect(document.querySelectorAll(".month .none")).toHaveLength(5);
});

const everything = coupleWedding({
  tasks: [coupleTask("Pick readings")],
  questions: [question("Any allergies?"), question("Colors?", { answer: "Sage", answeredBy: "Sofia", answeredOn: "2027-01-02" })],
  plannerPhone: "(555) 010-0199",
  later: [coupleTask("Far away", { dueDate: "2027-08-19" })],
  documents: [{ id: "contract", title: "Contract", updatedOn: "2027-01-01", needsYourOk: true }],
  files: [{ id: "f", name: "Plan.pdf", size: "2 MB" }],
  pictures: [{ id: "p", name: "Roses.gif", size: "1 KB" }],
});
const pages = [
  ["", everything],
  ["/documents/contract", coupleDocument()],
  ["/calendar", { previewOf: null, month: october() }],
] as const;

/** Leaves out what is meant to differ: the banner, addresses, switched-off buttons and the sign-out box. */
function same(html: string): string {
  const page = new DOMParser().parseFromString(html, "text/html");
  page.querySelectorAll(".preview, .not-in-preview, .bar a").forEach((element) => element.remove());
  page.querySelectorAll("[disabled]").forEach((element) => element.removeAttribute("disabled"));
  return page.body.innerHTML.replaceAll(PREVIEW, PAGE);
}

test.each(pages)("every previewed page is the couple's own page: %s", async (path, answer) => {
  const theirs = await open(PAGE + path, sofia, { [`GET /api${PAGE}${path}`]: answer });
  expect(theirs.text()).not.toContain("Preview.");
  const html = theirs.container.innerHTML;
  theirs.unmount();
  const preview = await open(PREVIEW + path, planner, { [`GET /api${PREVIEW}${path}`]: { ...answer, previewOf: "Sofia" } });
  expect(preview.text()).toContain("This is what Sofia sees.");
  expect(preview.text()).toContain("Back to planning");
  expect(preview.container.innerHTML).not.toContain(`"${PAGE}`);
  expect(same(preview.container.innerHTML)).toBe(same(html));
});

test("what the preview says before anyone has joined", async () => {
  const page = await open(PREVIEW, planner, { [`GET /api${PREVIEW}`]: everything });
  expect(page.text()).toContain("This is what the couple will see once they join.");
});

test("every link in the preview opens for the planner", async () => {
  const page = await open(PREVIEW, planner, { [`GET /api${PREVIEW}`]: everything });
  const addresses = [...page.container.querySelectorAll("a, img")].map(
    (element) => element.getAttribute("href") ?? element.getAttribute("src"),
  );
  // The server's test opens each of these.
  expect(new Set(addresses)).toEqual(
    new Set([
      "/",
      "tel:5550100199",
      "/planner",
      `/planner/weddings/${WEDDING}`,
      `${PREVIEW}/documents/contract`,
      `${PREVIEW}/calendar`,
      `${PREVIEW}/files/f`,
      `${PREVIEW}/files/p`,
    ]),
  );
});

test("looking cannot change anything", async () => {
  const page = await open(PREVIEW, planner, { [`GET /api${PREVIEW}`]: everything });
  const buttons = within(screen.getByRole("main")).getAllByRole("button", { hidden: true }) as HTMLButtonElement[];
  expect(buttons).toHaveLength(4);
  for (const button of buttons) {
    expect(button.disabled).toBe(true);
    await page.user.click(button);
  }
  page.unmount();
  const path = `${PREVIEW}/documents/contract`;
  const contract = await open(path, planner, { [`GET /api${path}`]: coupleDocument() });
  expect((screen.getByRole("button", { name: "I agree" }) as HTMLButtonElement).disabled).toBe(true);
  expect((screen.getByLabelText("Type your full name to agree") as HTMLInputElement).disabled).toBe(true);
  expect([...page.sent, ...contract.sent]).toEqual([]);
});

test("a page that isn't theirs says the same as one that doesn't exist", async () => {
  const page = await open(PAGE, sofia);
  await waitFor(() => expect(page.text()).toContain("This page isn't available"));
  expect(screen.getByRole("link", { name: "Go to my page" }).getAttribute("href")).toBe("/home");
});
