// What the planner reads and does on her side.

import { screen, waitFor, within } from "@testing-library/react";
import { expect, test } from "vitest";
import { october, open, planner, plannerTask, plannerWedding, question, refused, sendFile, WEDDING } from "./testing.tsx";
import type { ChecklistItem, PlannerDocument, PlannerWedding, Site } from "./types.ts";

const PAGE = `/planner/weddings/${WEDDING}`;
const DATA = `GET /api${PAGE}`;
const see = (changes: Partial<PlannerWedding>, answers = {}) =>
  open(PAGE, planner, { [DATA]: plannerWedding(changes), ...answers });
const press = (name: string) => screen.getByRole("button", { name });
const section = (id: string) => within(document.getElementById(id)!);

test("the planner gets a message to send until the code is used up", async () => {
  const page = await see({ openSpots: 2 });
  expect(page.text()).toContain("ABCD-2345");
  expect(page.text()).toContain("Works for 2 people, then switches off.");
  expect(screen.getByRole("link", { name: "Text it" }).getAttribute("href")).toMatch(/^sms:\?&body=Hi!%20I%20made/);
  expect(screen.getByRole("link", { name: "Email it" }).getAttribute("href")).toMatch(
    /^mailto:\?subject=Your%20wedding%20page&body=Hi!%20I/,
  );
  page.unmount();
  const one = await see({ openSpots: 1 });
  expect(one.text()).toContain("Works for one more person");
  one.unmount();
  const full = await see({ openSpots: 0 });
  expect(full.text()).toContain("Everyone's in, so the join code is switched off.");
  expect(full.container.innerHTML).not.toContain("sms:");
  expect(full.text()).not.toContain("ABCD-2345");
});

test("the planner is told when someone was turned away, and can let them in right there", async () => {
  let turnedAway = true;
  const here = (name: string, id: string, away: boolean) => ({ id, name, weddingDate: null, people: 2, questionsWaiting: 0, turnedAway: away });
  const answers = {
    "GET /api/planner": () => ({
      tasks: [],
      weddings: [here("Sofia & James", WEDDING, turnedAway), here("Priya & Dan", "2", false)],
    }),
    [DATA]: () => plannerWedding({ openSpots: 0, turnedAway }),
    [`POST /api${PAGE}/let-one-more-in`]: () => {
      turnedAway = false;
    },
    [`DELETE /api${PAGE}/turned-away`]: () => {
      turnedAway = false;
    },
  };
  const home = await open("/planner", planner, answers);
  expect(home.text()).toContain("Someone tried to join Sofia & James, but the join code is used up.");
  expect(home.text()).not.toContain("join Priya & Dan");
  await home.user.click(press("Let one more person in"));
  await waitFor(() => expect(home.text()).not.toContain("Someone tried to join"));
  expect(home.sent.map((each) => each.what)).toEqual([`POST /api${PAGE}/let-one-more-in`]);
  home.unmount();

  turnedAway = true;
  const wedding = await open(PAGE, planner, answers);
  expect(wedding.text()).toContain("tell them to type the same code again");
  await wedding.user.click(press("Leave them out"));
  await waitFor(() => expect(wedding.text()).not.toContain("Someone tried to join"));
  expect(wedding.sent.map((each) => each.what)).toEqual([`DELETE /api${PAGE}/turned-away`]);
});

test("the planner asks, rewords what is waiting, and deletes", async () => {
  let questions = [question("Colors?", { answer: "Sage", answeredBy: null, answeredOn: "2027-01-02" })];
  const path = `/api${PAGE}/questions`;
  const page = await open(PAGE, planner, {
    [DATA]: () => plannerWedding({ questions }),
    [`POST ${path}`]: (body: unknown) => {
      questions = [question((body as { words: string }).words, { id: "new" }), ...questions];
    },
    [`PUT ${path}/new`]: () => {
      questions = [{ ...questions[0]!, answer: "Peanuts", answeredBy: "Sofia", answeredOn: "2027-01-02" }, questions[1]!];
      return refused(409, "ANSWERED");
    },
    [`DELETE ${path}/Colors?`]: () => {
      questions = questions.filter((each) => each.id !== "Colors?");
    },
  });
  const here = section("questions");
  expect(page.text()).toContain("The couple, Jan 2");
  await page.user.type(here.getByLabelText("New question"), "Allergies?");
  await page.user.click(here.getByRole("button", { name: "Ask" }));
  await here.findByText("Waiting for an answer");
  await page.user.click(here.getByText("Change or delete"));
  await page.user.type(here.getByLabelText("Question"), " Any?");
  await page.user.click(here.getByRole("button", { name: "Save" }));
  // They answered in the meantime.
  await here.findByText("Peanuts");
  expect(page.sent.map((each) => each.body)).toEqual([{ words: "Allergies?" }, { words: "Allergies? Any?" }]);
  await page.user.click(here.getByLabelText("Delete: Colors?"));
  const row = within(here.getByText("Sage").closest("li")!);
  await page.user.click(row.getByRole("button", { name: "Delete question and answer" }));
  await waitFor(() => expect(page.text()).not.toContain("Sage"));
});

test("planner home lists open to-dos from every wedding by date", async () => {
  const tasks = [plannerTask("Overdue", { dueDate: "2027-01-02", late: true, weddingName: "Priya & Dan" })];
  const page = await open("/planner", planner, {
    "GET /api/planner": {
      tasks: [...tasks, plannerTask("Guest count", { forCouple: true })],
      weddings: [
        { id: "1", name: "Priya & Dan", weddingDate: "2027-08-07", people: 0, questionsWaiting: 0, turnedAway: false },
        { id: "2", name: "Sofia & James", weddingDate: null, people: 2, questionsWaiting: 1, turnedAway: false },
      ],
    },
  });
  for (const words of ["Jan 2 Late", "Waiting on couple", "Aug 7, 2027", "Nobody joined yet", "2 joined, 1 question waiting"]) {
    expect(page.text()).toContain(words);
  }
  expect(screen.getAllByRole("link", { name: "Priya & Dan" })).toHaveLength(2);
});

test("a new wedding opens as soon as it is made", async () => {
  const page = await open("/planner", planner, {
    "GET /api/planner": { tasks: [], weddings: [] },
    "POST /api/planner/weddings": { id: WEDDING },
    [DATA]: plannerWedding(),
  });
  expect(page.text()).toContain("No weddings yet.");
  await page.user.type(screen.getByLabelText("Names"), "Sofia & James");
  await page.user.click(press("Add wedding"));
  await screen.findByRole("heading", { name: "Private notes" });
  expect(page.at()).toBe(PAGE);
  expect(page.sent[0]?.body).toEqual({ name: "Sofia & James", date: "" });
});

test("a wedding two months away does not start out late", async () => {
  const steps = ["Venue", "Rings", "Vendors", "Kit", "Song"].map((title) => plannerTask(title));
  const page = await see({ later: steps });
  expect(page.text()).toContain("Nothing due in the next month.");
  expect(page.text()).toContain("Later, or no date yet (5)");
  expect(page.text()).not.toMatch(/Late\b(?!r)/);
});

test("a to-do can be changed and deleted, and shows what was saved", async () => {
  let title = "Book the venue";
  const task = `/api${PAGE}/tasks/1`;
  const page = await open(PAGE, planner, {
    [DATA]: () => plannerWedding({ tasks: title ? [plannerTask(title, { id: "1", dueDate: "2027-01-02" })] : [] }),
    [`PUT ${task}`]: (body: unknown) => {
      title = (body as { title: string }).title;
    },
    [`DELETE ${task}`]: () => {
      title = "";
    },
  });
  const edit = async () => {
    await page.user.click(screen.getByText("Edit", { selector: "summary" }));
    return screen.getByLabelText<HTMLInputElement>("To-do", { selector: "#title-1" });
  };
  const box = await edit();
  await page.user.clear(box);
  await page.user.type(box, "Book the barn");
  await page.user.selectOptions(section("todo").getAllByLabelText("Who does it")[0]!, "The couple");
  await page.user.click(section("todo").getByRole("button", { name: "Save" }));
  await screen.findByText("Book the barn", { selector: "strong" });
  expect(page.sent[0]?.body).toEqual({ title: "Book the barn", due: "2027-01-02", forCouple: true });
  expect(document.querySelector("#todo li details")?.hasAttribute("open")).toBe(false);

  expect((await edit()).value).toBe("Book the barn");
  await page.user.click(section("todo").getByRole("button", { name: "Delete" }));
  await waitFor(() => expect(page.text()).not.toContain("Book the barn"));
});

test("a box empties after adding, and other boxes keep what was typed", async () => {
  const page = await see({}, { [`POST /api${PAGE}/tasks`]: undefined });
  await page.user.type(screen.getByLabelText("New note"), "half a thought");
  await page.user.type(screen.getByLabelText("New to-do"), "Call the florist");
  await page.user.click(section("todo").getByRole("button", { name: "Add" }));
  await waitFor(() => expect((screen.getByLabelText("New to-do") as HTMLInputElement).value).toBe(""));
  expect((screen.getByLabelText("New note") as HTMLTextAreaElement).value).toBe("half a thought");
  expect(page.sent[0]?.body).toEqual({ title: "Call the florist", due: "", forCouple: false });
});

test("only real web addresses become links", async () => {
  const page = await see({}, { [`POST /api${PAGE}/links`]: refused(400, "BAD_LINK") });
  await page.user.type(screen.getByLabelText("New link"), "Board");
  await page.user.type(screen.getByLabelText("Address"), "http://example.com");
  await page.user.click(section("links").getByRole("button", { name: "Add" }));
  expect((await screen.findByRole("alert")).textContent).toContain("starting with https://");
  expect((screen.getByLabelText("Address") as HTMLInputElement).value).toBe("http://example.com");
  expect(page.sent[0]?.body).toEqual({ title: "Board", url: "http://example.com", audience: "COUPLE" });
});

test("one slip of the finger never deletes a note, a link or a payment", async () => {
  await see({
    notes: [{ id: "n", body: "Ask about a tent" }],
    links: [{ id: "l", title: "Board", url: "https://example.com", audience: "COUPLE" }],
    payments: [{ id: "p", title: "Deposit", amount: "5.00", dueDate: null, receivedOn: null, late: false }],
  });
  for (const place of ["notes", "links", "payments"]) {
    const button = section(place).getByRole("button", { name: /^Delete/ });
    expect(button.closest("details")?.hasAttribute("open"), place).toBe(false);
  }
});

test("a payment can be ticked, changed and deleted", async () => {
  const payment = { id: "1", title: "Deposit", amount: "1500.00", dueDate: "2027-01-02", receivedOn: null, late: true };
  const path = `/api${PAGE}/payments/1`;
  const page = await see({ payments: [payment] }, { [`PUT ${path}/received`]: undefined, [`PUT ${path}`]: undefined, [`DELETE ${path}`]: undefined });
  expect(page.text()).toContain("$1,500.00Due Jan 2, 2027 Late");
  await page.user.click(press("Mark received: Deposit"));
  await waitFor(() => expect(page.sent).toHaveLength(1));
  expect(page.sent[0]?.body).toEqual({ received: true });
  await page.user.type(screen.getByLabelText("Received on"), "2026-12-10");
  await page.user.click(section("payments").getByRole("button", { name: "Save" }));
  await waitFor(() => expect(page.sent[1]?.what).toBe(`PUT ${path}`));
  expect(page.sent[1]?.body).toEqual({ title: "Deposit", amount: "1500.00", due: "2027-01-02", receivedOn: "2026-12-10" });
  await page.user.click(section("payments").getByRole("button", { name: "Delete" }));
  await waitFor(() => expect(page.sent[2]?.what).toBe(`DELETE ${path}`));
});

const big = (size: number) => {
  const file = new File(["x"], "huge.pdf");
  Object.defineProperty(file, "size", { value: size });
  return file;
};

test.each([
  [big(25 * 1024 * 1024 + 1), "That file is over 25 MB. Try a smaller version."],
  [new File([], "empty.pdf"), "That file is empty. Pick another one."],
])("empty and huge files are refused with a reason, before uploading anything", async (file, words) => {
  const page = await see({});
  sendFile("Add a file (up to 25 MB)", file);
  expect((await screen.findByRole("alert")).textContent).toBe(words);
  expect(page.sent).toEqual([]);
});

test("an upload is only the planner's until shared", async () => {
  const file = { id: "f", name: "Seating.pdf", size: "2 MB", audience: "PLANNER" as const, uploadedOn: "2027-01-02" };
  const page = await see({ files: [file] }, { [`POST /api${PAGE}/files`]: { id: "2" }, [`PUT /api${PAGE}/files/f`]: undefined });
  expect((screen.getByLabelText("Who can see Seating.pdf") as HTMLSelectElement).value).toBe("PLANNER");
  expect(page.text()).toContain("2 MB, Jan 2");
  sendFile("Add a file (up to 25 MB)", new File(["%PDF"], "Menu.pdf"));
  await screen.findByText("Uploaded. Only you can see it until you pick who it's for.");
  const sent = page.sent[0]?.body as FormData;
  expect((sent.get("file") as File).name).toBe("Menu.pdf");
  await page.user.selectOptions(screen.getByLabelText("Who can see Seating.pdf"), "The couple");
  await page.user.click(section("files").getByRole("button", { name: "Save" }));
  await waitFor(() => expect(page.sent[1]?.body).toEqual({ audience: "COUPLE" }));
});

test("private notes and people can be changed and removed", async () => {
  const note = `/api${PAGE}/notes/n`;
  const person = `/api${PAGE}/people/m`;
  const page = await see(
    {
      notes: [{ id: "n", body: "Ask about a tent" }],
      people: [{ id: "m", personId: "p", name: "Jake", email: "jake@example.com" }],
    },
    { [`PUT ${note}`]: undefined, [`DELETE ${note}`]: undefined, [`DELETE ${person}`]: undefined },
  );
  await page.user.type(screen.getByLabelText("Private note"), "!");
  await page.user.click(section("notes").getByRole("button", { name: "Save" }));
  await waitFor(() => expect(page.sent[0]?.body).toEqual({ body: "Ask about a tent!" }));
  await page.user.click(section("notes").getByRole("button", { name: "Delete this note" }));
  await waitFor(() => expect(page.sent[1]?.what).toBe(`DELETE ${note}`));
  await page.user.click(screen.getByText("Remove", { selector: "summary" }));
  await page.user.click(press("Remove Jake"));
  await waitFor(() => expect(page.sent[2]?.what).toBe(`DELETE ${person}`));
});

const timeline = (changes: Partial<PlannerDocument> = {}): PlannerDocument => ({
  id: "d",
  title: "Timeline",
  weddingId: WEDDING,
  weddingName: "Sofia & James",
  editorText: "ceremony at 4",
  hasDraft: true,
  version: 1,
  publishedOn: "2027-01-02",
  audience: "COUPLE",
  needsAgreement: true,
  agreements: [],
  ...changes,
});
const DOCUMENT = `${PAGE}/documents/d`;

test("throwing away a draft brings back the published text", async () => {
  let saved = timeline();
  const page = await open(DOCUMENT, planner, {
    [`GET /api${DOCUMENT}`]: () => saved,
    [`DELETE /api${DOCUMENT}/draft`]: () => {
      saved = timeline({ editorText: "ceremony at 3", hasDraft: false });
    },
  });
  expect(page.text()).toContain("Version 1, published Jan 2. Seen by: The couple.");
  expect(page.text()).toContain("You have changes that aren't published.");
  await page.user.click(press("Throw away draft"));
  await screen.findByText("Draft thrown away. This is the published version.");
  expect((screen.getByLabelText("Timeline") as HTMLTextAreaElement).value).toBe("ceremony at 3");
  await waitFor(() => expect(page.text()).not.toContain("You have changes"));
});

test("saving a draft and publishing say what happened and keep what is typed meanwhile", async () => {
  let finish = () => {};
  const page = await open(DOCUMENT, planner, {
    [`GET /api${DOCUMENT}`]: () => timeline(),
    [`PUT /api${DOCUMENT}/draft`]: () => new Promise<void>((resolve) => (finish = resolve)),
    [`POST /api${DOCUMENT}/publish`]: undefined,
  });
  const box = screen.getByLabelText("Timeline") as HTMLTextAreaElement;
  await page.user.type(box, "!");
  await page.user.click(press("Save as draft"));
  await page.user.type(box, "?");
  finish();
  await screen.findByText("Draft saved. Only you can see it.");
  expect(page.sent[0]?.body).toEqual({ text: "ceremony at 4!" });
  expect(box.value).toBe("ceremony at 4!?");
  await page.user.click(press("Publish"));
  await screen.findByText("Published.");
  expect(page.sent[1]?.body).toEqual({ text: "ceremony at 4!?" });
});

test("a document someone agreed to cannot be deleted", async () => {
  const agreement = { personId: "p", number: 1, typedName: "Sofia Reyes", email: "sofia@example.com", agreedOn: "2027-01-03" };
  const page = await open(DOCUMENT, planner, {
    [`GET /api${DOCUMENT}`]: timeline({ agreements: [agreement] }),
    [`DELETE /api${DOCUMENT}`]: refused(409, "AGREED"),
    [`PUT /api${DOCUMENT}`]: undefined,
  });
  expect(page.text()).toContain("Version 1, Jan 3, 2027");
  await page.user.click(screen.getByText("Delete this document"));
  await page.user.click(press("Delete document"));
  expect((await screen.findByRole("alert")).textContent).toContain("Someone agreed to this, so it can't be deleted.");
  await page.user.click(screen.getByLabelText("Ask the couple to agree to it"));
  await page.user.selectOptions(screen.getByLabelText("Who can see it once it's published"), "Only me");
  await page.user.click(press("Save settings"));
  await screen.findByText("Settings saved.");
  expect(page.sent[1]?.body).toEqual({ title: "Timeline", audience: "PLANNER", needsAgreement: false });
});

test("changing the list only changes the next weddings", async () => {
  const items: ChecklistItem[] = [
    { id: "1", title: "Tour three venues", amount: 11, unit: "MONTHS", forCouple: false },
    { id: "2", title: "Pack the kit", amount: 1, unit: "DAYS", forCouple: false },
    { id: "3", title: "Pick a song", amount: null, unit: null, forCouple: true },
  ];
  const page = await open("/planner/checklist", planner, {
    "GET /api/planner/checklist": items,
    "POST /api/planner/checklist": undefined,
    "PUT /api/planner/checklist/2": undefined,
  });
  for (const words of ["11 months before, you", "1 day before, you", "Any time, the couple"]) {
    expect(page.text()).toContain(words);
  }
  await page.user.type(screen.getByLabelText("New step"), "Write a card");
  await page.user.click(press("Add"));
  await waitFor(() => expect(page.sent).toHaveLength(1));
  expect(page.sent[0]?.body).toEqual({ title: "Write a card", amount: null, unit: "MONTHS", forCouple: false });
  await page.user.click(screen.getAllByText("Edit")[1]!);
  await page.user.click(screen.getAllByRole("button", { name: "Save" })[1]!);
  await waitFor(() => expect(page.sent[1]?.body).toEqual({ title: "Pack the kit", amount: 1, unit: "DAYS", forCouple: false }));
});

test("the planner's calendar shows every wedding", async () => {
  const task = { title: "Dans speech", done: true, late: false, weddingId: WEDDING, weddingName: "Priya & Dan", forCouple: true };
  await open("/planner/calendar", planner, {
    "GET /api/planner/calendar": october({ "2027-10-14": { tasks: [task], today: true, weddings: ["Priya & Dan"] } }),
  });
  const shown = screen.getByRole("link", { name: "Dans speech" });
  expect(shown.getAttribute("href")).toBe(PAGE);
  expect(shown.parentElement?.textContent).toBe("Dans speechPriya & Dan (couple)Done");
  expect(shown.parentElement?.className).toBe("done theirs");
  expect(shown.closest("li")?.className).toBe("now");
});

test("search links go to where each thing is", async () => {
  const found = (kind: string) => ({ kind, id: "x", title: `a ${kind}`, weddingId: WEDDING, weddingName: "Sofia & James" });
  const page = await open("/planner/search?q=florist", planner, {
    "GET /api/planner/search?q=florist": ["Wedding", "File", "Document", "Link", "Private note", "To-do"].map(found),
    "GET /api/planner/search?q=nothing": [],
  });
  const goes = (kind: string) => screen.getByRole("link", { name: `a ${kind}` }).getAttribute("href");
  expect(goes("Wedding")).toBe(PAGE);
  expect(goes("File")).toBe(`${PAGE}/files/x`);
  expect(goes("Document")).toBe(`${PAGE}/documents/x`);
  expect([goes("Link"), goes("Private note"), goes("To-do")]).toEqual([`${PAGE}#links`, `${PAGE}#notes`, `${PAGE}#todo`]);
  const box = screen.getByLabelText("Search every wedding") as HTMLInputElement;
  expect(box.value).toBe("florist");
  await page.user.clear(box);
  await page.user.type(box, "nothing{Enter}");
  await screen.findByText("Nothing matches. Try fewer letters.");
  expect(page.at()).toBe("/planner/search?q=nothing");
});

const site: Site = {
  name: "Juniper & Vale",
  tagline: "",
  about: "",
  email: "",
  phone: "",
  instagram: "",
  facebook: "",
  tiktok: "",
  photoVersion: "abc",
  photoWords: "",
  extraPhotos: {},
  extraPhotoWords: {},
};

test("a link to anywhere else is not saved and nothing she typed is lost", async () => {
  const page = await open("/planner/website", planner, {
    "GET /api/planner/website": site,
    "PUT /api/planner/website": refused(400, "LINKS", ["Instagram", "TikTok"]),
  });
  await page.user.type(screen.getByLabelText("About you"), "A long story she just wrote");
  await page.user.type(screen.getByLabelText("Instagram name or link"), "my page");
  await page.user.click(press("Save"));
  expect((await screen.findByRole("alert")).textContent).toBe(
    "Not saved yet. Check Instagram and TikTok: use your name there, or paste the link to your page.",
  );
  expect((screen.getByLabelText("About you") as HTMLTextAreaElement).value).toBe("A long story she just wrote");
  expect((screen.getByLabelText("Instagram name or link") as HTMLInputElement).value).toBe("my page");
});

test("what the planner writes is saved, and the page shows the links it made", async () => {
  let saved = site;
  const page = await open("/planner/website", planner, {
    "GET /api/planner/website": () => saved,
    "PUT /api/planner/website": (body: unknown) => {
      saved = { ...site, ...(body as Site), instagram: "https://www.instagram.com/juniper.vale" };
    },
  });
  await page.user.type(screen.getByLabelText("Instagram name or link"), "@juniper.vale");
  await page.user.click(press("Save"));
  await screen.findByText("Saved. Your website shows it now.");
  const { photoVersion: _, photoWords: __, extraPhotos: ___, extraPhotoWords: ____, ...boxes } = site;
  expect(page.sent[0]?.body).toEqual({ ...boxes, instagram: "@juniper.vale" });
  await screen.findByDisplayValue("https://www.instagram.com/juniper.vale");
});

test("a file that is not a photo changes nothing, and a photo can be taken down", async () => {
  const page = await open("/planner/website", planner, {
    "GET /api/planner/website": site,
    "PUT /api/planner/website/photo": refused(400, "NOT_A_PHOTO"),
    "DELETE /api/planner/website/photo": undefined,
  });
  expect(screen.getByRole("img").getAttribute("src")).toBe("/photo?v=abc");
  sendFile("New photo", new File(["x"], "x.png", { type: "image/png" }));
  expect((await screen.findByRole("alert")).textContent).toContain("couldn't be opened as a photo");
  await page.user.click(press("Remove photo"));
  await waitFor(() => expect(page.sent[1]?.what).toBe("DELETE /api/planner/website/photo"));
});

test("each spot for a photo has its own picture, and changing one leaves the others alone", async () => {
  const page = await open("/planner/website", planner, {
    "GET /api/planner/website": { ...site, extraPhotos: { WIDE: "w1" } },
    "PUT /api/planner/website/photo/TALL": undefined,
    "DELETE /api/planner/website/photo/WIDE": undefined,
  });
  const wide = within(screen.getByRole("region", { name: "Wide photo" }));
  expect(wide.getByRole("img").getAttribute("src")).toBe("/photo/WIDE?v=w1");
  await page.user.click(wide.getByRole("button", { name: "Remove photo" }));
  await waitFor(() => expect(page.sent[0]?.what).toBe("DELETE /api/planner/website/photo/WIDE"));
  const tall = within(screen.getByRole("region", { name: "Tall photo" }));
  expect(tall.queryByRole("img")).toBeNull();
  sendFile("Add a photo", new File(["x"], "x.png", { type: "image/png" }), tall);
  await tall.findByText("Your new photo is on the website.");
  expect(page.sent[1]?.what).toBe("PUT /api/planner/website/photo/TALL");
});

test("she says what is in a photo", async () => {
  const page = await open("/planner/website", planner, {
    "GET /api/planner/website": { ...site, extraPhotos: { WIDE: "w1" }, extraPhotoWords: { WIDE: "Tables" } },
    "PUT /api/planner/website/photo-words": undefined,
  });
  const wide = within(screen.getByRole("region", { name: "Wide photo" }));
  const box = wide.getByLabelText<HTMLInputElement>("What's in it, for people who can't see it");
  expect(box.value).toBe("Tables");
  await page.user.type(box, " in blush");
  await page.user.click(wide.getByRole("button", { name: "Save description" }));
  await wide.findByText("Saved.");
  expect(page.sent[0]?.body).toEqual({ spot: "WIDE", words: "Tables in blush" });
  // No photo, nothing to describe.
  expect(within(screen.getByRole("region", { name: "Tall photo" })).queryByLabelText(/What's in it/)).toBeNull();
});

test("every wedding is listed next to her pages, with the open one marked, and a new one joins the list", async () => {
  const listed = [
    { id: WEDDING, name: "Sofia & Jim", weddingDate: "2027-06-19", people: 1, turnedAway: false },
    { id: "2", name: "Priya & Dan", weddingDate: null, people: 0, turnedAway: false },
  ];
  let times = 0;
  const page = await open(`/planner/weddings/${WEDDING}`, planner, {
    [`GET /api/planner/weddings/${WEDDING}`]: plannerWedding(),
    "GET /api/planner/weddings": () => (++times === 1 ? listed.slice(0, 1) : listed),
    "GET /api/planner/checklist": [],
  });
  const list = () => within(screen.getByRole("navigation", { name: "Weddings and pages" }));
  expect(list().getByRole("link", { name: /Sofia & Jim/ }).getAttribute("aria-current")).toBe("page");
  expect(list().queryByRole("link", { name: /Priya/ })).toBeNull();
  await page.user.click(list().getByRole("link", { name: "Your checklist" }));
  await screen.findByRole("heading", { level: 1, name: "Your checklist" });
  expect(list().getByRole("link", { name: /Priya & Dan/ }).textContent).toContain("No date yetNobody joined yet");
  expect(list().getByRole("link", { name: /Sofia & Jim/ }).getAttribute("aria-current")).toBeNull();
  expect(list().getByRole("link", { name: "New wedding" }).getAttribute("href")).toBe("/planner#new");
});

test("the business name is on every page", async () => {
  const page = await see({});
  expect(screen.getByRole("link", { name: "Juniper & Vale" }).getAttribute("href")).toBe("/");
  await page.user.click(screen.getByRole("link", { name: "Weddings" }));
  expect(page.at()).toBe("/planner");
  page.unmount();
  await open("/join", { ...planner, role: null });
  expect(screen.getByRole("link", { name: "Juniper & Vale" }).getAttribute("href")).toBe("/");
});
